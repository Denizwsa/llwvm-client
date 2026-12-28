package gg.llwvm.feature.account;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import gg.llwvm.mixin.accessor.MinecraftAccessor;
import java.nio.file.Path;
import gg.llwvm.util.browser.BrowserUtil;
import gg.llwvm.util.microsoft.MicrosoftLogin;
import gg.llwvm.util.microsoft.deviceauth.MinecraftDeviceAuth;
import gg.llwvm.util.microsoft.deviceauth.MsaDeviceFlow;
import gg.llwvm.util.microsoft.deviceauth.exceptions.ExceptionMicrosoftAuthorizationPending;
import gg.llwvm.util.microsoft.deviceauth.response.MsaDeviceCode;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.UUID;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.User;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;

public final class LlwvmAccounts {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final Random RANDOM = new Random();
   private static List<String> words;
   private static List<LlwvmAccounts.Account> accounts;
   private static volatile String pending;
   private static volatile Thread pendingThread;

   private LlwvmAccounts() {
   }

   private static File file() {
      return new File(Path.of("llwvm").toFile(), "accounts.json");
   }

   public static List<LlwvmAccounts.Account> all() {
      if (accounts == null) {
         load();
      }

      return accounts;
   }

   /** Stored UUID for a saved account name (for skin resolution), or null. */
   public static UUID uuidOf(String name) {
      if (name == null) {
         return null;
      }
      for (LlwvmAccounts.Account account : all()) {
         if (account.name.equalsIgnoreCase(name)) {
            return parseStoredUuid(account.uuid);
         }
      }
      return null;
   }

   private static UUID parseStoredUuid(String id) {
      if (id == null || id.isBlank()) {
         return null;
      }
      String compact = id.replace("-", "").trim();
      try {
         if (compact.length() == 32) {
            return UUID.fromString(
               compact.substring(0, 8) + "-" + compact.substring(8, 12) + "-" + compact.substring(12, 16)
                  + "-" + compact.substring(16, 20) + "-" + compact.substring(20));
         }
         return UUID.fromString(id.trim());
      } catch (Exception ignored) {
         return null;
      }
   }

   private static void load() {
      accounts = new ArrayList<>();

      try (Reader reader = new FileReader(file())) {
         List<LlwvmAccounts.Account> saved = (List<LlwvmAccounts.Account>)GSON.fromJson(reader, (new TypeToken<List<LlwvmAccounts.Account>>() {}).getType());
         if (saved != null) {
            accounts.addAll(saved);
         }
      } catch (Exception var5) {
      }

      User session = Minecraft.getInstance().getUser();
      if (accounts.stream().noneMatch(a -> a.name.equalsIgnoreCase(session.getName()))) {
         boolean microsoft = tokenExpiry(session.getAccessToken()) > 0L;
         accounts.add(0, new LlwvmAccounts.Account(session.getName(), session.getProfileId().toString(), session.getAccessToken(), microsoft));
         save();
      }
   }

   private static synchronized void save() {
      try {
         File target = file();
         File parent = target.getParentFile();
         if (parent != null) parent.mkdirs();
         try (Writer writer = new FileWriter(target)) {
            GSON.toJson(accounts, writer);
         }
      } catch (Exception ignored) {
      }
   }

   public static boolean isActive(LlwvmAccounts.Account account) {
      return account.name.equalsIgnoreCase(Minecraft.getInstance().getUser().getName());
   }

   public static void use(LlwvmAccounts.Account account) {
      if (account == null) return;
      account.lastUsed = System.currentTimeMillis();
      save();
      if (account.expired() && account.renewable()) {
         refresh(account, () -> apply(account));
         return;
      }
      apply(account);
   }

   public static LlwvmAccounts.Account find(String name) {
      if (name == null) return null;
      for (LlwvmAccounts.Account account : all()) {
         if (account.name.equalsIgnoreCase(name)) return account;
      }
      return null;
   }

   public static String activeProxyId() {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getUser() == null) return null;
      LlwvmAccounts.Account account = find(mc.getUser().getName());
      if (account == null || account.proxyId == null || account.proxyId.isBlank()) return null;
      return account.proxyId;
   }

   public static void setProxy(LlwvmAccounts.Account account, String proxyId) {
      if (account == null) return;
      account.proxyId = proxyId == null || proxyId.isBlank() ? null : proxyId;
      save();
   }

   public static String proxyIdOf(LlwvmAccounts.Account account) {
      return account == null || account.proxyId == null || account.proxyId.isBlank() ? null : account.proxyId;
   }

   private static void apply(LlwvmAccounts.Account account) {
      account.lastUsed = System.currentTimeMillis();
      ((MinecraftAccessor) Minecraft.getInstance()).setLlwvmUser(
            new User(account.name, parseUuid(account.uuid), account.token, Optional.empty(), Optional.empty()));
      save();
   }

   private static final java.util.Set<String> refreshing = java.util.concurrent.ConcurrentHashMap.newKeySet();

   /** Renews an account's access token from its refresh token, then runs after. */
   public static void refresh(LlwvmAccounts.Account account, Runnable after) {
      if (!account.renewable() || !refreshing.add(account.name.toLowerCase(java.util.Locale.ROOT))) {
         return;
      }
      Thread thread = new Thread(() -> {
         try {
            String msa = gg.llwvm.util.microsoft.MicrosoftRefreshToken.refreshToMsa(account.refresh);
            MicrosoftLogin.LoginData data = MicrosoftLogin.logInByAccessToken(msa);
            if (data != null && data.isGood()) {
               Minecraft.getInstance().execute(() -> {
                  account.token = data.mcToken;
                  if (data.newRefreshToken != null && !data.newRefreshToken.isEmpty()) {
                     account.refresh = data.newRefreshToken;
                  }
                  account.expires = tokenExpiry(account.token);
                  save();
                  if (after != null) {
                     after.run();
                  }
               });
            }
         } catch (Throwable ignored) {
         } finally {
            refreshing.remove(account.name.toLowerCase(java.util.Locale.ROOT));
         }
      }, "wsamiaw token refresh");
      thread.setDaemon(true);
      thread.start();
   }

   /** Background renewal for every expired-but-renewable saved account. */
   public static void refreshExpired() {
      for (LlwvmAccounts.Account account : all()) {
         if (account.expired() && account.renewable()) {
            refresh(account, null);
         }
      }
   }

   public static void remove(LlwvmAccounts.Account account) {
      all().remove(account);
      save();
   }

   private static volatile String lastNotice;
   private static void notify(String title, String message) {
      lastNotice = title + ": " + message;
   }
   public static String lastNotice() { return lastNotice; }

   private static void added(LlwvmAccounts.Account account) {
      Minecraft.getInstance().execute(() -> {
         all().removeIf(a -> a.name.equalsIgnoreCase(account.name));
         all().add(account);
         save();
         use(account);
         notify("Signed in as " + account.name, account.microsoft ? "Microsoft account" : "Offline account");
      });
   }

   private static void failed(String title, String reason) {
      Minecraft.getInstance().execute(() -> notify(title, reason));
   }

   public static void addOffline(String name) {
      name = name.trim();
      if (!name.matches("[A-Za-z0-9_]{1,16}")) {
         notify("Invalid username", "1 to 16 letters, numbers or _");
      } else {
         added(new LlwvmAccounts.Account(name, "", "", false));
      }
   }

   public static String randomName() {
      if (words == null) {
         try (var in = LlwvmAccounts.class.getResourceAsStream("/assets/llwvm/wordlist.txt")) {
            String text = in == null ? "player" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
            words = List.of(text.split("\n"));
         } catch (Exception e) {
            words = List.of("player");
         }
      }

      String name;
      do {
         name = StringUtils.capitalize(words.get(RANDOM.nextInt(words.size())).trim())
            + StringUtils.capitalize(words.get(RANDOM.nextInt(words.size())).trim())
            + RANDOM.nextInt(99999);
      } while (name.length() > 16 || !name.matches("[A-Za-z0-9_]+"));

      return name;
   }

   public static void addMicrosoft() {
      cancel();
      pending = "Opening your browser…";
      Thread thread = new Thread(() -> {
         try {
            MsaDeviceFlow flow = MinecraftDeviceAuth.generateMinecraftDeviceFlow();
            MsaDeviceCode code = flow.generateDeviceCode();
            String url = code.verificationUri() + "?otc=" + code.userCode();
            boolean opened = BrowserUtil.open(url);
            copy(url);
            pending = opened
               ? "Finish signing in in your browser (code " + code.userCode() + ")"
               : "Browser did not open — link copied, paste it in your browser: " + url;
            String accessToken = null;
            long deadline = code.expiresIn();

            while (accessToken == null && System.currentTimeMillis() < deadline) {
               if (Thread.currentThread() != pendingThread) {
                  return;
               }

               try {
                  accessToken = flow.getAccessToken();
               } catch (ExceptionMicrosoftAuthorizationPending ignored) {
                  Thread.sleep(Math.max(1000L, code.interval()));
               } catch (Throwable pollError) {
                  throw pollError;
               }
            }

            if (accessToken == null) {
               failed("Sign in timed out", "The code expired, try again");
            } else {
               pending = "Signing in to Minecraft…";
               MicrosoftLogin.LoginData data = MicrosoftLogin.logInByAccessToken(accessToken);
               if (data != null && data.isGood() && data.username != null && !data.username.isEmpty()) {
                  String uuid = data.uuid == null ? "" : data.uuid.replace("-", "");
                  added(new LlwvmAccounts.Account(data.username, uuid, data.mcToken, true, data.newRefreshToken));
               } else {
                  failed("Couldn't sign in", "This account doesn't own Minecraft or Microsoft didn't return a Minecraft token");
               }
            }
         } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            failed("Sign-in cancelled", "Microsoft sign-in was interrupted");
         } catch (Throwable t) {
            // `MinecraftDeviceAuth`/Apache HttpClient can throw `NoClassDefFoundError`;
            // the UI must still show a message instead of silently doing nothing.
            failed("Couldn't sign in", String.valueOf(t.getMessage()));
         } finally {
            finish();
         }
      }, "wsamiaw Microsoft login");
      pendingThread = thread;
      thread.setDaemon(true);
      thread.start();
   }

   /**
    * Sign in from a session string. Accepts `username:token`, `username:uuid:token`,
    * Localts `username:M.C...` (Microsoft refresh token, run through
    * oauth20_token.srf -> XBL -> XSTS -> login_with_xbox) and raw MCA `eyJ...`.
    * `M.C...` is a refresh token, NOT a Minecraft access token; no network call
    * can turn an expired `M.C...` into a premium session.
    */
   public static void addSession(String raw) {
      if (raw == null) return;
      cancel();
      pending = "Signing in with session…";
      Thread thread = new Thread(() -> applySession(raw), "wsamiaw session login");
      pendingThread = thread;
      thread.setDaemon(true);
      thread.start();
   }

   /** Load a session from a dropped .txt file. Scans for the `user:token` / Localts line, not the header. */
   public static void addSessionFile(File file) {
      if (file == null) return;
      cancel();
      pending = "Signing in with " + file.getName() + "…";
      Thread thread = new Thread(() -> {
         try {
            String text = new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            applySession(extractSessionPayload(text));
         } catch (Throwable e) {
            failed("Couldn't read session", String.valueOf(e.getMessage()));
         } finally {
            finish();
         }
      }, "wsamiaw session login");
      pendingThread = thread;
      thread.setDaemon(true);
      thread.start();
   }

   private static void applySession(String raw) {
      try {
         String payload = extractSessionPayload(raw);

         // Bare MCA token (optionally buried in a labelled line): the profile
         // name is resolved from the token itself during validation below.
         java.util.regex.Matcher bare = java.util.regex.Pattern
                 .compile("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
                 .matcher(payload);
         boolean bareToken = bare.find();

         String name;
         String token;
         String uuid = "";
         if (bareToken) {
            token = bare.group();
            name = "";
         } else {
            int colon = payload.indexOf(':');
            if (colon <= 0 || colon >= payload.length() - 1) {
               failed("Invalid session", "Expected username:token");
               return;
            }

            name = payload.substring(0, colon).trim();
            token = payload.substring(colon + 1).trim();

            // `username:uuid:token` form
            int secondColon = token.indexOf(':');
            if (secondColon > 0) {
               uuid = token.substring(0, secondColon).trim().replace("-", "");
               token = token.substring(secondColon + 1).trim();
            }

            if (!name.matches("[A-Za-z0-9_]{1,16}") || token.length() < 8) {
               failed("Invalid session", "Bad username or token");
               return;
            }
         }

         boolean microsoft = true;
         String refresh = null;
         if (gg.llwvm.util.microsoft.MicrosoftRefreshToken.looksLikeRefreshToken(token)) {
            refresh = token;
            // Localts `M.C...`: Microsoft refresh token, exchange for MSA then MCA.
            String msa = gg.llwvm.util.microsoft.MicrosoftRefreshToken.refreshToMsa(token);
            MicrosoftLogin.LoginData data = MicrosoftLogin.logInByAccessToken(msa);
            if (data == null || !data.isGood() || data.mcToken == null) {
               throw new IllegalStateException("Microsoft refresh accepted but no Minecraft token returned");
            }

            token = data.mcToken;
            if (data.newRefreshToken != null && !data.newRefreshToken.isEmpty()) {
               refresh = data.newRefreshToken;
            }
            name = data.username != null && !data.username.isEmpty() ? data.username : name;
            uuid = data.uuid != null ? data.uuid.replace("-", "") : uuid;
         } else if (token.startsWith("eyJ")) {
            long expiry = tokenExpiry(token);
            if (expiry > 0L && System.currentTimeMillis() > expiry) {
               failed("Token expired", "This access token expired; get a fresh token or an M.C... refresh token");
               return;
            }
            // Raw Minecraft access token (MCA); validate profile. Fall back to MSA->XBL if it isn't MCA.
            MicrosoftLogin.LoginData data = MicrosoftLogin.logInByMinecraftToken(token);
            if (data == null || !data.isGood()) {
               data = MicrosoftLogin.logInByAccessToken(token);
            }

            if (data != null && data.isGood()) {
               token = data.mcToken != null ? data.mcToken : token;
               if (data.newRefreshToken != null && !data.newRefreshToken.isEmpty()) {
                  refresh = data.newRefreshToken;
               }
               name = data.username != null && !data.username.isEmpty() ? data.username : name;
               uuid = data.uuid != null ? data.uuid.replace("-", "") : uuid;
            }
            if (name == null || name.isBlank()) {
               failed("Couldn't sign in", "Token does not belong to a Minecraft profile");
               return;
            }
         }

         added(new LlwvmAccounts.Account(name, uuid, token, microsoft, refresh));
      } catch (Throwable e) {
         failed("Couldn't sign in", String.valueOf(e.getMessage()));
      } finally {
         finish();
      }
   }

   private static String extractSessionPayload(String raw) {
      if (raw == null) return "";
      String trimmed = raw.trim();
      String[] lines = trimmed.split("\\r?\\n");
      // Localts exports prepend `Thanks for choosing Localts!`; scan for the real session line.
      for (String line : lines) {
         String s = line.trim();
         if (s.isEmpty() || s.startsWith("#")) continue;
         if (s.toLowerCase(java.util.Locale.ROOT).startsWith("thanks for choosing")) continue;
         if (s.contains("M.C") || s.contains("eyJ")) return s;
      }

      for (String line : lines) {
         String s = line.trim();
         if (s.isEmpty() || s.startsWith("#")) continue;
         if (s.toLowerCase(java.util.Locale.ROOT).startsWith("thanks for choosing")) continue;
         if (s.contains(":")) return s;
      }

      return trimmed;
   }

   public static void addCookie(File cookieFile) {
      cancel();
      pending = cookieFile == null ? "Choose a cookie file…" : "Signing in with " + cookieFile.getName() + "…";
      Thread thread = new Thread(() -> {
         try {
            try {
               File file = cookieFile;
               if (file == null) return;
               MicrosoftLogin.LoginData data = MicrosoftLogin.cookieLogIn(file);
               added(new LlwvmAccounts.Account(data.username, data.uuid, data.mcToken, true));
            } catch (Exception e) {
               failed("Couldn't sign in", String.valueOf(e.getMessage()));
            }
         } finally {
            finish();
         }
      }, "wsamiaw cookie login");
      pendingThread = thread;
      thread.setDaemon(true);
      thread.start();
   }

   private static void finish() {
      if (Thread.currentThread() == pendingThread) {
         pending = null;
         pendingThread = null;
      }
   }

   public static void cancel() {
      Thread thread = pendingThread;
      pendingThread = null;
      pending = null;
      if (thread != null) {
         thread.interrupt();
      }
   }

   public static String pending() {
      return pending;
   }

   private static void copy(String text) {
      try {
         Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
      } catch (Exception var2) {
      }
   }

   static long tokenExpiry(String token) {
      try {
         String[] parts = token.split("\\.");
         if (parts.length < 2) {
            return 0L;
         }

         JsonObject payload = new JsonParser().parse(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)).getAsJsonObject();
         return payload.has("exp") ? payload.get("exp").getAsLong() * 1000L : 0L;
      } catch (Exception e) {
         return 0L;
      }
   }

   private static UUID parseUuid(String uuid) {
      if (uuid == null || uuid.isEmpty()) {
         return UUID.randomUUID();
      }
      if (uuid.contains("-")) {
         try {
            return UUID.fromString(uuid);
         } catch (Exception e) {
            return UUID.randomUUID();
         }
      }
      try {
         return UUID.fromString(uuid.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
      } catch (Exception e) {
         return UUID.randomUUID();
      }
   }

   public static final class Account {
      public String name;
      public String uuid;
      public String token;
      public boolean microsoft;
      public long expires;
      /** Microsoft refresh token: lets an expired access token be renewed. */
      public String refresh;
      /** Optional proxy binding (ProxyEntry.id) used for this account's connections. */
      public String proxyId;
      /** Epoch millis of the last time this account was selected. */
      public long lastUsed;

      Account(String name, String uuid, String token, boolean microsoft) {
         this(name, uuid, token, microsoft, null);
      }

      Account(String name, String uuid, String token, boolean microsoft, String refresh) {
         this.name = name;
         this.uuid = uuid;
         this.token = token;
         this.microsoft = microsoft;
         this.refresh = refresh;
         this.expires = microsoft ? LlwvmAccounts.tokenExpiry(token) : 0L;
      }

      public boolean expired() {
         return this.microsoft && this.expires > 0L && System.currentTimeMillis() > this.expires;
      }

      /** Expired but renewable with the stored refresh token. */
      public boolean renewable() {
         return this.refresh != null && !this.refresh.isEmpty();
      }
   }
}
