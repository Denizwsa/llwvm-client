package wsa.llwvm.util.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Minimal Discord IPC client speaking the same JSON framing the official
 * library uses, over the local domain socket. No native library, no download
 * and no game-sdk dependency: this is what makes presence work on Linux.
 */
final class DiscordIpc {
   private static final int OP_HANDSHAKE = 0;
   private static final int OP_FRAME = 1;
   private static final AtomicLong NONCE = new AtomicLong();

   private SocketChannel channel;
   private OutputStream out;
   private volatile boolean ready;
   private final AtomicBoolean closed = new AtomicBoolean(true);
   private Thread reader;
   private long clientId;
   /** Last activity sent, reused when Discord rejects an asset key. */
   private volatile JsonObject lastActivity;
   private volatile boolean assetsSupported = true;
   private volatile boolean assetRetried;
   private volatile boolean accepted;

   boolean isReady() {
      return this.ready && !this.closed.get();
   }

   /** Blocking. Returns true when the handshake reply landed. */
   boolean connect(long clientId) {
      for (int attempt = 1; attempt <= 3; attempt++) {
         if (this.connectOnce(clientId)) {
            return true;
         }
         if (attempt < 3) {
            try {
               Thread.sleep(300L * attempt);
            } catch (InterruptedException interrupted) {
               Thread.currentThread().interrupt();
               return false;
            }
         }
      }
      return false;
   }

   private boolean connectOnce(long clientId) {
      this.close();
      this.clientId = clientId;
      String path = socketPath();
      if (path == null) {
         // Discord not running: the presence retries with backoff, keep quiet.
         return false;
      }

      try {
         SocketChannel socket = SocketChannel.open(StandardProtocolFamily.UNIX);
         socket.connect(UnixDomainSocketAddress.of(path));
         socket.configureBlocking(true);
         this.channel = socket;
         this.out = Channels.newOutputStream(socket);
         this.closed.set(false);
         this.ready = false;
         this.accepted = false;
         this.handshake(clientId);
         this.startReader();
         long deadline = System.currentTimeMillis() + 6000L;
         while (!this.ready && !this.closed.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20L);
         }
         if (this.ready) {
            System.out.println("[Wsamiaw] Discord IPC ready on " + path);
         } else {
            System.out.println("[Wsamiaw] Discord IPC handshake timed out on " + path);
         }
         return this.ready;
      } catch (Throwable t) {
         this.close();
         System.out.println("[Wsamiaw] Discord IPC connect failed: " + t);
         return false;
      }
   }

   /** True when a local Discord socket is present and writable. */
   static boolean socketAvailable() {
      return socketPath() != null;
   }

   private static String socketPath() {
      String runtime = System.getenv("XDG_RUNTIME_DIR");
      String uid = uid();
      java.util.List<String> dirs = new java.util.ArrayList<>(3);
      if (runtime != null && !runtime.isEmpty()) {
         dirs.add(runtime);
      }
      if (uid != null) {
         dirs.add("/run/user/" + uid);
      }
      dirs.add("/tmp");
      for (String dir : dirs) {
         for (int i = 0; i < 10; i++) {
            File socket = new File(dir, "discord-ipc-" + i);
            if (socket.exists() && socket.canWrite()) {
               return socket.getAbsolutePath();
            }
         }
      }
      return null;
   }

   /** Numeric uid from /proc, so the runtime dir is found even without XDG_RUNTIME_DIR. */
   private static String uid() {
      try (java.io.BufferedReader reader = new java.io.BufferedReader(
         new java.io.InputStreamReader(new java.io.FileInputStream("/proc/self/status"), StandardCharsets.UTF_8))) {
         String line;
         while ((line = reader.readLine()) != null) {
            if (line.startsWith("Uid:")) {
               String[] parts = line.trim().split("\\s+");
               if (parts.length > 1) {
                  return parts[1];
               }
            }
         }
      } catch (Throwable ignored) {
      }
      return null;
   }

   private void handshake(long clientId) {
      JsonObject body = new JsonObject();
      body.addProperty("v", 1);
      body.addProperty("client_id", String.valueOf(clientId));
      this.write(OP_HANDSHAKE, body);
   }

   /** Latest presence fields; null clears the activity. */
   void setActivity(String details, String state, long startEpoch, String largeImage, String largeText) {
      if (!this.isReady()) {
         return;
      }
      JsonObject activity = new JsonObject();
      // explicit Playing type: some Discord builds drop a payload without it
      activity.addProperty("type", 0);
      if (details != null && !details.isEmpty()) {
         activity.addProperty("details", trim(details, 128));
      }
      if (state != null && !state.isEmpty()) {
         activity.addProperty("state", trim(state, 128));
      }
      if (startEpoch > 0L) {
         JsonObject timestamps = new JsonObject();
         timestamps.addProperty("start", startEpoch);
         activity.add("timestamps", timestamps);
      }
      if ((largeImage != null && !largeImage.isEmpty()) || (largeText != null && !largeText.isEmpty())) {
         JsonObject assets = new JsonObject();
         if (largeImage != null && !largeImage.isEmpty()) {
            assets.addProperty("large_image", largeImage);
         }
         if (largeText != null && !largeText.isEmpty()) {
            assets.addProperty("large_text", trim(largeText, 128));
         }
         activity.add("assets", assets);
      }

      this.assetRetried = false;
      this.lastActivity = this.assetsSupported ? activity : withoutAssets(activity);
      this.sendActivity(this.lastActivity);
   }

   private void sendActivity(JsonObject activity) {
      JsonObject args = new JsonObject();
      args.addProperty("pid", ProcessHandle.current().pid());
      args.add("activity", activity);
      JsonObject frame = new JsonObject();
      frame.addProperty("cmd", "SET_ACTIVITY");
      frame.add("args", args);
      frame.addProperty("nonce", String.valueOf(NONCE.incrementAndGet()));
      this.write(OP_FRAME, frame);
   }

   private static JsonObject withoutAssets(JsonObject activity) {
      // Old Gson: deepCopy is protected, so round-trip through the parser.
      JsonObject copy = new JsonParser().parse(activity.toString()).getAsJsonObject();
      copy.remove("assets");
      return copy;
   }

   private static String trim(String value, int max) {
      String clean = value.replace('\n', ' ').replace('\r', ' ');
      return clean.length() <= max ? clean : clean.substring(0, max);
   }

   private synchronized void write(int op, JsonObject payload) {
      if (this.out == null || this.closed.get()) {
         return;
      }
      try {
         byte[] json = payload.toString().getBytes(StandardCharsets.UTF_8);
         ByteBuffer buffer = ByteBuffer.allocate(8 + json.length).order(ByteOrder.LITTLE_ENDIAN);
         buffer.putInt(op);
         buffer.putInt(json.length);
         buffer.put(json);
         buffer.flip();
         while (buffer.hasRemaining()) {
            this.out.write(buffer.get());
         }
         this.out.flush();
      } catch (Throwable t) {
         this.close();
      }
   }

   private void startReader() {
      this.reader = new Thread(this::readLoop, "Discord-IPC-Reader");
      this.reader.setDaemon(true);
      this.reader.start();
   }

   private void readLoop() {
      try {
         InputStream in = Channels.newInputStream(this.channel);
         byte[] header = new byte[8];
         while (!this.closed.get()) {
            if (!readFully(in, header, 8)) {
               break;
            }
            ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            int op = h.getInt();
            int length = h.getInt();
            if (length < 0 || length > 1 << 20) {
               break;
            }
            byte[] body = new byte[length];
            if (!readFully(in, body, length)) {
               break;
            }
            if (op == OP_FRAME) {
               this.handleFrame(new String(body, StandardCharsets.UTF_8));
            }
         }
      } catch (Throwable ignored) {
      } finally {
         if (!this.closed.get()) {
            this.close();
         }
      }
   }

   private static boolean readFully(InputStream in, byte[] target, int length) throws IOException {
      int offset = 0;
      while (offset < length) {
         int read = in.read(target, offset, length - offset);
         if (read < 0) {
            return false;
         }
         offset += read;
      }
      return true;
   }

   private void handleFrame(String json) {
      try {
         JsonObject frame = new JsonParser().parse(json).getAsJsonObject();
         String cmd = frame.has("cmd") ? frame.get("cmd").getAsString() : "";
         String evt = frame.has("evt") && !frame.get("evt").isJsonNull() ? frame.get("evt").getAsString() : "";
         if ("DISPATCH".equals(cmd) && "READY".equals(evt)) {
            this.ready = true;
            System.out.println("[Wsamiaw] Discord IPC handshake accepted (user "
               + userTag(frame) + ")");
            /* Anything queued before READY is dropped by Discord, so the last
               activity is replayed once the handshake lands. */
            JsonObject pending = this.lastActivity;
            if (pending != null) {
               this.sendActivity(pending);
            }
         } else if ("ERROR".equals(evt) || "INVALID_PAYLOAD".equals(evt)) {
            System.out.println("[Wsamiaw] Discord IPC error: " + json);
            this.handleAssetError(frame);
         } else if ("SET_ACTIVITY".equals(cmd) && evt.isEmpty() && !this.accepted) {
            this.accepted = true;
            System.out.println("[Wsamiaw] Discord presence accepted: " + this.describe(this.lastActivity));
         }
      } catch (Throwable ignored) {
      }
   }

   /** Short summary of a sent activity, so the log shows what Discord accepted. */
   private String describe(JsonObject activity) {
      if (activity == null) {
         return "(none)";
      }
      StringBuilder text = new StringBuilder();
      for (String field : new String[]{"details", "state"}) {
         if (activity.has(field) && !activity.get(field).isJsonNull()) {
            if (text.length() > 0) {
               text.append(" | ");
            }
            text.append(field).append('=').append(activity.get(field).getAsString());
         }
      }
      return text.length() == 0 ? "(empty)" : text.toString();
   }

   /** Re-sends the current activity; Discord forgets it after a socket recycle. */
   void replay() {
      JsonObject activity = this.lastActivity;
      if (activity != null && this.isReady()) {
         this.sendActivity(activity);
      }
   }

   /**
    * Discord rejects the whole activity when an asset key is not uploaded for
    * the application. Text-only presence still works, so drop the assets and
    * send it again instead of leaving the profile blank.
    */
   private void handleAssetError(JsonObject frame) {
      JsonObject activity = this.lastActivity;
      if (activity == null || this.assetRetried || !activity.has("assets")) {
         return;
      }
      String message = "";
      try {
         JsonObject data = frame.getAsJsonObject("data");
         message = data != null && data.has("message") ? data.get("message").getAsString() : "";
      } catch (Throwable ignored) {
      }
      if (!message.toLowerCase(java.util.Locale.ROOT).contains("asset")) {
         return;
      }
      this.assetRetried = true;
      this.assetsSupported = false;
      JsonObject stripped = withoutAssets(activity);
      this.lastActivity = stripped;
      this.sendActivity(stripped);
      System.out.println("[Wsamiaw] Discord asset rejected, presence sent without images");
   }

   private static String userTag(JsonObject frame) {
      try {
         JsonObject data = frame.getAsJsonObject("data");
         JsonObject user = data.getAsJsonObject("user");
         String name = user.has("username") ? user.get("username").getAsString() : "?";
         String disc = user.has("discriminator") ? user.get("discriminator").getAsString() : "0";
         return name + "#" + disc;
      } catch (Throwable t) {
         return "?";
      }
   }

   synchronized void close() {
      if (this.closed.getAndSet(true)) {
         return;
      }
      this.ready = false;
      try {
         if (this.out != null) {
            this.out.close();
         }
      } catch (Throwable ignored) {
      }
      try {
         if (this.channel != null) {
            this.channel.close();
         }
      } catch (Throwable ignored) {
      }
      this.out = null;
      this.channel = null;
   }
}
