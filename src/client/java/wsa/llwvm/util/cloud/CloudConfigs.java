package wsa.llwvm.util.cloud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import wsa.llwvm.WsamiawClient;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Client for the wsamiaw cloud config store. Catalog reads are anonymous, the
 * upload/delete routes need a dashboard bearer token obtained from
 * /client/login (username or email plus password, no captcha).
 */
public final class CloudConfigs {
   public static final String BASE = "https://api.wsamiaw.com";
   private static final Pattern NAME = Pattern.compile("^[a-zA-Z0-9_-]{1,48}$");
   private static final Object LOCK = new Object();

   private static volatile String token = "";
   private static volatile String account = "";
   private static volatile String notice = "";
   private static volatile boolean busy;
   private static volatile List<Item> catalog = Collections.emptyList();
   private static boolean loadedToken;

   private CloudConfigs() {
   }

   public static final class Item {
      public final String name;
      public final String author;
      public final long updatedAt;
      public final int downloads;
      public final int reviews;
      public final double stars;
      public final boolean mine;

      Item(String name, String author, long updatedAt, int downloads, int reviews, double stars, boolean mine) {
         this.name = name;
         this.author = author;
         this.updatedAt = updatedAt;
         this.downloads = downloads;
         this.reviews = reviews;
         this.stars = stars;
         this.mine = mine;
      }
   }

   private static final class Reply {
      final boolean ok;
      final int status;
      final String body;

      Reply(boolean ok, int status, String body) {
         this.ok = ok;
         this.status = status;
         this.body = body;
      }

      JsonObject json() {
         try {
            return new JsonParser().parse(this.body).getAsJsonObject();
         } catch (Throwable t) {
            return new JsonObject();
         }
      }

      String error() {
         JsonObject object = this.json();
         if (object.has("error")) {
            return object.get("error").getAsString();
         }
         if (this.status == 401) {
            return "unauthorized";
         }
         if (this.status == 403) {
            return "forbidden";
         }
         if (this.status == 429) {
            return "rate_limited";
         }
         return this.ok ? "" : "http_" + this.status;
      }
   }

   public static boolean busy() {
      return busy;
   }

   public static String notice() {
      return notice;
   }

   public static void clearNotice() {
      notice = "";
   }

   public static boolean loggedIn() {
      loadToken();
      return !token.isEmpty();
   }

   public static String account() {
      loadToken();
      return account;
   }

   public static boolean tryAutoLogin() {
      String launchToken = getLaunchToken();
      if (launchToken != null && !launchToken.isEmpty()) {
         synchronized (LOCK) {
            token = launchToken;
            notice = "Signed in via launcher";
         }
         saveToken();
         return true;
      }
      return false;
   }

   private static String getLaunchToken() {
      try {
         File file = tokenFile();
         if (file.isFile()) {
            JsonObject object = new JsonParser()
               .parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8))
               .getAsJsonObject();
            if (object.has("token")) {
               return object.get("token").getAsString();
            }
         }
      } catch (Throwable ignored) {
      }
      return "";
   }

   public static List<Item> catalog() {
      return catalog;
   }

   public static boolean validName(String name) {
      return name != null && NAME.matcher(name).matches();
   }

   public static File configsFolder() {
      File folder = new File(WsamiawClient.instance().clientFolder(), "configs");
      folder.mkdirs();
      return folder;
   }

   public static File localFile(String name) {
      return new File(configsFolder(), name + ".json");
   }

   /** Cloud revision this machine last downloaded, 0 when unknown. */
   public static long downloadedRevision(String name) {
      try {
         JsonObject meta = meta();
         if (meta.has(name) && meta.get(name).isJsonPrimitive()) {
            return meta.get(name).getAsLong();
         }
      } catch (Throwable ignored) {
      }
      return 0L;
   }

   public static boolean upToDate(Item item) {
      return downloadedRevision(item.name) == item.updatedAt && localFile(item.name).isFile();
   }

   public static boolean stale(Item item) {
      long revision = downloadedRevision(item.name);
      return localFile(item.name).isFile() && revision > 0L && revision != item.updatedAt;
   }

   private static File metaFile() {
      return new File(configsFolder(), ".cloud-meta.json");
   }

   private static JsonObject meta() {
      try {
         File file = metaFile();
         if (file.isFile()) {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            return new JsonParser().parse(text).getAsJsonObject();
         }
      } catch (Throwable ignored) {
      }
      return new JsonObject();
   }

   private static void setRevision(String name, long revision) {
      JsonObject object = meta();
      object.addProperty(name, revision);
      try {
         Files.write(metaFile().toPath(), object.toString().getBytes(StandardCharsets.UTF_8));
      } catch (Throwable ignored) {
      }
   }

   private static File tokenFile() {
      return new File(System.getProperty("user.home", "."), ".wsamiaw/cloud.json");
   }

   private static void loadToken() {
      if (loadedToken) {
         return;
      }
      loadedToken = true;
      try {
         File file = tokenFile();
         if (file.isFile()) {
            JsonObject object = new JsonParser()
               .parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8))
               .getAsJsonObject();
            if (object.has("token")) {
               token = object.get("token").getAsString();
            }
            if (object.has("account")) {
               account = object.get("account").getAsString();
            }
         }
      } catch (Throwable ignored) {
      }
   }

   private static void saveToken() {
      try {
         File file = tokenFile();
         File parent = file.getParentFile();
         if (parent != null) {
            parent.mkdirs();
         }
         JsonObject object = new JsonObject();
         object.addProperty("token", token);
         object.addProperty("account", account);
         Files.write(file.toPath(), object.toString().getBytes(StandardCharsets.UTF_8));
      } catch (Throwable ignored) {
      }
   }

   public static void setLaunchToken(String launchToken) {
      if (launchToken != null && !launchToken.isEmpty()) {
         synchronized (LOCK) {
            token = launchToken;
            notice = "Signed in via launcher";
         }
         saveToken();
      }
   }

   public static void logout() {
      synchronized (LOCK) {
         token = "";
         account = "";
         catalog = Collections.emptyList();
         notice = "Signed out";
      }
      try {
         File file = tokenFile();
         if (file.isFile()) {
            file.delete();
         }
      } catch (Throwable ignored) {
      }
   }

   /**
    * The launcher licence gate already knows the account name, so the cloud card
    * starts with it filled in. Password entry is only the fallback path.
    */
   public static String prefill() {
      String name = wsa.llwvm.util.LicenseStore.username();
      return name == null ? "" : name.trim();
   }

   /**
    * Blocking. Opens the browser on the site's Discord authorisation page and
    * polls until the account is confirmed, so no password is ever typed.
    * Call from a worker thread.
    */
   public static String discordLogin() {
      if (busy) {
         return "Already talking to the cloud";
      }
      busy = true;
      try {
         Reply start = request("GET", "/auth/discord/client/start", null, null);
         if (!start.ok) {
            return "Could not start Discord sign-in";
         }
         JsonObject begin = start.json();
         String poll = string(begin, "poll_token");
         String url = string(begin, "url");
         if (poll.isEmpty() || url.isEmpty()) {
            return "Could not start Discord sign-in";
         }
         notice = "Discord onayı bekleniyor…";
         if (!openBrowser(url)) {
            notice = "Link copied - open it in your browser";
         }
         for (int i = 0; i < 150; i++) {
            Thread.sleep(2000L);
            Reply polled = request("GET", "/auth/discord/client/poll?token=" + poll, null, null);
            JsonObject json = polled.json();
            if ("expired".equals(string(json, "error"))) {
               notice = "";
               return "Discord request expired, try again";
            }
            if (!polled.ok || !bool(json, "completed")) {
               continue;
            }
            String fresh = string(json, "token");
            if (fresh.isEmpty()) {
               notice = "";
               return "Discord sign-in returned no token";
            }
            String who = string(json, "email");
            if (who.isEmpty()) {
               who = string(json, "username");
            }
            Reply profile = request("GET", "/client/profile", null, fresh);
            if (profile.ok) {
               JsonObject me = profile.json();
               String named = string(me, "email");
               if (named.isEmpty()) {
                  named = string(me, "username");
               }
               if (!named.isEmpty()) {
                  who = named;
               }
            }
            synchronized (LOCK) {
               token = fresh;
               account = who;
               notice = "Signed in as " + who;
            }
            saveToken();
            return "";
         }
         notice = "";
         return "Discord sign-in timed out";
      } catch (Throwable t) {
         notice = "";
         return "Could not reach the cloud";
      } finally {
         busy = false;
      }
   }

   /** Opens a URL in the desktop browser, falling back to xdg-open with the link copied. */
   private static boolean openBrowser(String url) {
      try {
         java.awt.Desktop desktop = java.awt.Desktop.isDesktopSupported() ? java.awt.Desktop.getDesktop() : null;
         if (desktop != null && desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
            desktop.browse(java.net.URI.create(url));
            return true;
         }
      } catch (Throwable ignored) {
      }
      try {
         new ProcessBuilder("xdg-open", url).start();
         return true;
      } catch (Throwable ignored) {
      }
      try {
         java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
            .setContents(new java.awt.datatransfer.StringSelection(url), null);
      } catch (Throwable ignored) {
      }
      return false;
   }

   /** Blocking. Call from a worker thread. */
   public static String login(String accountName, String password) {
      String name = accountName == null ? "" : accountName.trim();
      if (name.isEmpty() || password == null || password.isEmpty()) {
         return "Enter your email or username and password";
      }
      busy = true;
      try {
         JsonObject body = new JsonObject();
         body.addProperty("email", name);
         body.addProperty("username", name);
         body.addProperty("password", password);
         Reply reply = request("POST", "/client/login", body.toString(), null);
         JsonObject json = reply.json();
         if (!reply.ok) {
            String error = reply.error();
            if ("invalid_input".equals(error)) {
               return "Enter your email or username and password";
            }
            if ("invalid_credentials".equals(error) || reply.status == 401) {
               return "Wrong credentials";
            }
            if (json.has("needs_2fa") || "2fa_required".equals(error) || "invalid_pending".equals(error)) {
               return "This account needs 2FA - use the website once to finish login";
            }
            if ("email_unverified".equals(error)) {
               return "Verify your email first";
            }
            if ("rate_limited".equals(error)) {
               return "Too many attempts - try later";
            }
            return "Sign-in failed (" + error + ")";
         }
         String fresh = json.has("token") ? json.get("token").getAsString() : "";
         if (fresh.isEmpty()) {
            return "Sign-in failed (no token)";
         }
         synchronized (LOCK) {
            token = fresh;
            account = json.has("email") ? json.get("email").getAsString() : name;
            notice = "Signed in as " + account;
         }
         saveToken();
         return "";
      } catch (Throwable t) {
         return "Could not reach the cloud";
      } finally {
         busy = false;
      }
   }

   /** Blocking. Refreshes the public catalog; only marks items as yours when signed in. */
   public static String refresh() {
      busy = true;
      try {
         Reply reply = request("GET", "/configs/catalog", null, loggedIn() ? token : null);
         if (!reply.ok) {
            String error = reply.error();
            return "Could not load the catalog (" + error + ")";
         }
         JsonObject json = reply.json();
         JsonArray array = json.has("configs") && json.get("configs").isJsonArray()
            ? json.getAsJsonArray("configs")
            : new JsonArray();
         List<Item> items = new ArrayList<>();
         for (JsonElement element : array) {
            if (element == null || !element.isJsonObject()) {
               continue;
            }
            JsonObject row = element.getAsJsonObject();
            String name = string(row, "name");
            if (name == null || name.isEmpty()) {
               continue;
            }
            items.add(new Item(
               name,
               string(row, "author"),
               number(row, "updated_at"),
               (int)number(row, "downloads"),
               (int)number(row, "review_count"),
               decimal(row, "avg_stars"),
               bool(row, "mine")
            ));
         }
         items.sort((a, b) -> Long.compare(b.updatedAt, a.updatedAt));
         catalog = Collections.unmodifiableList(items);
         return "";
      } catch (Throwable t) {
         return "Could not reach the cloud";
      } finally {
         busy = false;
      }
   }

   /** Blocking. Saves the config into the local configs folder. */
   public static String download(Item item) {
      if (item == null) {
         return "Nothing to download";
      }
      busy = true;
      try {
         // New cloud store first: catalog and payload live in the same DB. The
         // old order only hit /configs/{name}, where client-uploaded configs
         // have no legacy site asset, so every download showed not_found.
         String[] paths = {
            "/user/cloud-configs/" + item.name + "?type=config",
            "/user/configs/" + item.name + "?type=config",
            "/configs/" + item.name
         };
         String payload = null;
         for (String path : paths) {
            Reply reply = request("GET", path, null, loggedIn() ? token : null);
            if (!reply.ok) {
               continue;
            }
            JsonObject json = reply.json();
            if (json.has("data") && json.get("data").isJsonObject()) {
               payload = json.getAsJsonObject("data").toString();
               break;
            }
            if (!json.has("error") && reply.body.trim().startsWith("{")) {
               payload = reply.body;
               break;
            }
         }
         if (payload == null) {
            return "Download failed (not_found)";
         }
         Files.write(localFile(item.name).toPath(), payload.getBytes(StandardCharsets.UTF_8));
         setRevision(item.name, item.updatedAt);
         return "";
      } catch (Throwable t) {
         return "Could not reach the cloud";
      } finally {
         busy = false;
      }
   }

   /** Blocking. Uploads the local config under the given cloud name. */
   public static String upload(String name) {
      if (!validName(name)) {
         return "Names use letters, numbers, - and _ only (48 max)";
      }
      if (!loggedIn()) {
         return "Sign in first";
      }
      File file = localFile(name);
      if (!file.isFile()) {
         return "No local config named " + name;
      }
      busy = true;
      try {
         String body = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
         Reply reply = request("PUT", "/user/configs/" + name, body, token);
         if (!reply.ok) {
            String error = reply.error();
            switch (error) {
               case "unauthorized":
               case "forbidden":
                  return "Session expired - sign in again";
               case "name_taken":
                  return "That name is taken by another account";
               case "limit_reached":
                  return "Cloud limit reached (32 configs)";
               case "invalid_body":
                  return "Config is too large (256 KB max)";
               case "invalid_json":
                  return "Config file is not valid JSON";
               default:
                  return "Upload failed (" + error + ")";
            }
         }
         setRevision(name, System.currentTimeMillis());
         return "";
      } catch (Throwable t) {
         return "Could not reach the cloud";
      } finally {
         busy = false;
      }
   }

   /** Blocking. Removes one of your own configs from the cloud. */
   public static String remove(Item item) {
      if (item == null || !loggedIn()) {
         return "Sign in first";
      }
      busy = true;
      try {
         Reply reply = request("DELETE", "/user/configs/" + item.name, null, token);
         if (!reply.ok) {
            return "Delete failed (" + reply.error() + ")";
         }
         setRevision(item.name, 0L);
         return "";
      } catch (Throwable t) {
         return "Could not reach the cloud";
      } finally {
         busy = false;
      }
   }

   public static void announce(String message) {
      notice = message;
   }

   private static Reply request(String method, String path, String body, String bearer) {
      HttpURLConnection connection = null;
      try {
         URL url = new URL(BASE + path);
         connection = (HttpURLConnection)url.openConnection();
         connection.setRequestMethod(method);
         connection.setConnectTimeout(8000);
         connection.setReadTimeout(12000);
         connection.setRequestProperty("Accept", "application/json");
         connection.setRequestProperty("User-Agent", "Wsamiaw/6.9.0");
         if (bearer != null && !bearer.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + bearer);
         }
         if (body != null) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = connection.getOutputStream()) {
               out.write(bytes);
            }
         }
         int status = connection.getResponseCode();
         InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
         StringBuilder builder = new StringBuilder();
         if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
               String line;
               while ((line = reader.readLine()) != null) {
                  builder.append(line);
               }
            }
         }
         String text = builder.length() == 0 ? "{}" : builder.toString();
         return new Reply(status >= 200 && status < 300, status, text);
      } catch (Throwable t) {
         return new Reply(false, 0, "{\"error\":\"" + escape(t.getClass().getSimpleName().toLowerCase(Locale.ROOT)) + "\"}");
      } finally {
         if (connection != null) {
            connection.disconnect();
         }
      }
   }

   private static String escape(String text) {
      return text.replace("\\", "\\\\").replace("\"", "\\\"");
   }

   private static String string(JsonObject object, String key) {
      try {
         return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
      } catch (Throwable t) {
         return "";
      }
   }

   private static long number(JsonObject object, String key) {
      try {
         return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsLong() : 0L;
      } catch (Throwable t) {
         return 0L;
      }
   }

   private static double decimal(JsonObject object, String key) {
      try {
         return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsDouble() : 0.0;
      } catch (Throwable t) {
         return 0.0;
      }
   }

   private static boolean bool(JsonObject object, String key) {
      try {
         return object.has(key) && object.get(key).isJsonPrimitive() && object.get(key).getAsBoolean();
      } catch (Throwable t) {
         return false;
      }
   }
}
