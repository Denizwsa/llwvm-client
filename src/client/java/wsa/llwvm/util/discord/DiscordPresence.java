package wsa.llwvm.util.discord;

import de.jcm.discordgamesdk.Core;
import de.jcm.discordgamesdk.CreateParams;
import de.jcm.discordgamesdk.activity.Activity;
import de.jcm.discordgamesdk.activity.ActivityType;
import wsa.llwvm.Constants;
import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/**
 * Discord presence. Primary path is the raw local IPC socket, which needs no
 * native library and works on every Linux install; the game SDK is only a
 * fallback for platforms whose IPC socket Java cannot open.
 */
public final class DiscordPresence {
   /** Application owning the presence; same id the old wsamiaw-mcp manager used. */
   public static final long APPLICATION_ID = 1529849620442779749L;
   private static final String LARGE_TEXT = Constants.CLIENT_NAME + " " + Constants.CLIENT_VERSION;
   private static final DiscordPresence INSTANCE = new DiscordPresence();
   private static final Object LIBRARY_LOCK = new Object();
   private static boolean libraryLoaded;
   private static boolean libraryFailed;

   private final Object lock = new Object();
   private final DiscordIpc ipc = new DiscordIpc();
   private Core core;
   private Thread callbackThread;
   private Instant start;
   private long startEpoch;
   private String lastDetails = "";
   private String lastState = "";
   private long lastSent;
   /**
    * The application has no uploaded asset keys, and a rejected key kills the
    * whole activity instead of just the image, so presence ships text-only.
    */
   private boolean assets = false;
   private boolean reportedFailure;
   private boolean active;
   private boolean hookRegistered;
   private long lastConnectAttempt;
   private long reconnectDelay = 5000L;
   private int reconnectFailures;
   private final java.util.concurrent.atomic.AtomicBoolean connecting = new java.util.concurrent.atomic.AtomicBoolean();
   private int generation;

   private DiscordPresence() {
   }

   public static DiscordPresence getInstance() {
      return INSTANCE;
   }

   public static boolean ipcSupported() {
      String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
      return !os.contains("windows");
   }

   private static boolean loadLibrary() {
      synchronized (LIBRARY_LOCK) {
         if (libraryLoaded || libraryFailed) {
            return libraryLoaded;
         }
         File cached = new File(Minecraft.getInstance().gameDirectory, "Wsamiaw/natives/discord_game_sdk-2.5.6"
            + (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows") ? ".dll" : ".so"));
         if (cached.isFile()) {
            try {
               Core.init(cached);
               libraryLoaded = true;
               return true;
            } catch (Throwable ignored) {
            }
         }
         try {
            Core.initFromClasspath();
            libraryLoaded = true;
            return true;
         } catch (Throwable classpath) {
            try {
               Core.initDownload();
               libraryLoaded = true;
               return true;
            } catch (Throwable download) {
               System.out.println("[Wsamiaw] Discord native load failed: " + classpath + " / " + download);
               libraryFailed = true;
               return false;
            }
         }
      }
   }

   public boolean start(int token) {
      return this.start(token, APPLICATION_ID);
   }

   /**
    * Connects and publishes the first presence. Safe to call repeatedly while
    * running; the generation token rejects stale init threads.
    */
   public boolean start(int token, long applicationId) {
      synchronized (this.lock) {
         if (token < this.generation) {
            return false;
         }
         this.generation = token;
         if (this.active) {
            return true;
         }

         this.lastDetails = "";
         this.lastState = "";
         this.reportedFailure = false;
         this.lastConnectAttempt = System.currentTimeMillis();

         /*
          * When Discord's socket exists, the raw IPC is the only correct path.
          * The game SDK against a partial IPC implementation answers every
          * frame except SET_ACTIVITY with an error, so it stays Windows-only.
          */
         if (ipcSupported() && DiscordIpc.socketAvailable()) {
            this.active = true;
            this.registerHook();
            if (this.ipc.connect(applicationId)) {
               this.touchStart();
               this.update("Main Menu", Constants.CLIENT_NAME + " " + Constants.CLIENT_VERSION);
               return true;
            }
            System.out.println("[Wsamiaw] Discord IPC not ready, retrying while the game runs");
            return false;
         }

         if (!loadLibrary()) {
            return false;
         }
         CreateParams params = new CreateParams();
         Core started;
         try {
            params.setClientID(applicationId);
            params.setFlags(CreateParams.Flags.NO_REQUIRE_DISCORD);
            started = new Core(params);
         } catch (Throwable t) {
            System.out.println("[Wsamiaw] Discord RPC init failed: " + t);
            return false;
         } finally {
            params.close();
         }

         this.active = true;
         this.core = started;
         this.touchStart();
         this.registerHook();
         Thread pump = new Thread(this::pumpCallbacks, "Discord-RPC-Callback");
         pump.setDaemon(true);
         this.callbackThread = pump;
         pump.start();
         System.out.println("[Wsamiaw] Discord SDK fallback active");
         this.update("Main Menu", Constants.CLIENT_NAME + " " + Constants.CLIENT_VERSION);
         return true;
      }
   }

   private void registerHook() {
      if (!this.hookRegistered) {
         this.hookRegistered = true;
         Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "Discord-RPC-Shutdown"));
      }
   }

   private void touchStart() {
      this.start = Instant.now();
      this.startEpoch = System.currentTimeMillis() / 1000L;
   }

   private void pumpCallbacks() {
      Thread self = Thread.currentThread();
      while (self == this.callbackThread && !self.isInterrupted()) {
         Core current = this.core;
         if (current == null || !current.isOpen()) {
            break;
         }
         try {
            current.runCallbacks();
         } catch (Throwable ignored) {
         }
         try {
            Thread.sleep(100L);
         } catch (InterruptedException e) {
            break;
         }
      }
   }

   public void update(String details, String state) {
      if (details == null || state == null || details.isEmpty() || state.isEmpty()) {
         return;
      }

      if (this.active && ipcSupported() && this.core == null && !this.ipc.isReady()
         && System.currentTimeMillis() - this.lastConnectAttempt > this.reconnectDelay
         && this.connecting.compareAndSet(false, true)) {
         /* Discord restarted or was launched after the client: reconnect on a
            background thread. ipc.connect() blocks for seconds (handshake
            deadline x retries) and update() runs on the render thread, so a
            synchronous reconnect froze the game for seconds at a time. */
         this.lastConnectAttempt = System.currentTimeMillis();
         Thread reconnect = new Thread(() -> {
            try {
               if (this.ipc.connect(APPLICATION_ID)) {
                  this.touchStart();
                  /* fresh socket: the activity has to be published again */
                  this.lastDetails = "";
                  this.lastState = "";
                  this.reconnectDelay = 5000L;
                  this.reconnectFailures = 0;
               } else if (++this.reconnectFailures <= 6) {
                  // Discord closed: back off instead of hammering the socket
                  // (and the log) every couple of seconds.
                  this.reconnectDelay = Math.min(300_000L, this.reconnectDelay * 2L);
               }
            } finally {
               this.connecting.set(false);
            }
         }, "Discord-RPC-Reconnect");
         reconnect.setDaemon(true);
         reconnect.start();
         return;
      }

      boolean unchanged = details.equals(this.lastDetails) && state.equals(this.lastState);
      if (unchanged && System.currentTimeMillis() - this.lastSent < 25_000L) {
         return;
      }

      if (this.ipc.isReady()) {
         this.ipc.setActivity(details, state, this.startEpoch, this.assets ? "llwvm" : null, this.assets ? LARGE_TEXT : null);
         this.lastDetails = details;
         this.lastState = state;
         this.lastSent = System.currentTimeMillis();
         return;
      }

      Core current = this.core;
      if (current == null || !current.isOpen()) {
         return;
      }
      boolean published = this.publish(current, details, state, this.assets);
      if (!published && this.assets) {
         this.assets = false;
         published = this.publish(current, details, state, false);
      }
      if (published) {
         this.lastDetails = details;
         this.lastState = state;
         this.lastSent = System.currentTimeMillis();
      }
   }

   private boolean publish(Core current, String details, String state, boolean withAssets) {
      Activity activity = new Activity();
      try {
         activity.setType(ActivityType.PLAYING);
         activity.setDetails(clamp(details));
         activity.setState(clamp(state));
         activity.timestamps().setStart(this.start);
         if (withAssets) {
            activity.assets().setLargeImage("llwvm");
            activity.assets().setLargeText(LARGE_TEXT);
            activity.assets().setSmallImage("minecraft");
            activity.assets().setSmallText("Minecraft 1.21.11");
         }
         current.activityManager().updateActivity(activity);
         return true;
      } catch (Throwable t) {
         if (!this.reportedFailure) {
            this.reportedFailure = true;
            System.out.println("[Wsamiaw] Discord presence update failed: " + t);
         }
         return false;
      } finally {
         activity.close();
      }
   }

   private static String clamp(String text) {
      return text.length() <= 128 ? text : text.substring(0, 127) + "\u2026";
   }

   public void shutdown() {
      Core current;
      Thread pump;
      synchronized (this.lock) {
         ++this.generation;
         this.active = false;
         current = this.core;
         this.core = null;
         pump = this.callbackThread;
         this.callbackThread = null;
         this.lastDetails = "";
         this.lastState = "";
      }
      this.ipc.close();
      if (current != null) {
         try {
            current.activityManager().clearActivity();
         } catch (Throwable ignored) {
         }
         try {
            if (current.isOpen()) {
               current.close();
            }
         } catch (Throwable ignored) {
         }
      }
      if (pump != null && pump != Thread.currentThread()) {
         pump.interrupt();
      }
   }

   public boolean isRunning() {
      return this.active;
   }

   public String uptime() {
      Instant since = this.start;
      if (since == null) {
         return "";
      }
      long minutes = Duration.between(since, Instant.now()).toMinutes();
      if (minutes < 1L) {
         return "just started";
      }
      long hours = minutes / 60L;
      long remainder = minutes % 60L;
      return hours > 0L ? hours + "h " + remainder + "m" : remainder + "m";
   }
}
