package wsa.llwvm.util.account;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import wsa.llwvm.util.ClientIntegrity;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import wsa.llwvm.util.LicenseVerifier;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Resolves and loads the Discord avatar linked to the signed-in wsamiaw account. */
public final class AccountAvatar {
   private static final String API = "https://api.wsamiaw.com/client/username-login";
   private static final long RETRY_MS = 5L * 60L * 1000L;

   private static final ConcurrentHashMap<String, Identifier> LOADED = new ConcurrentHashMap<>();
   private static final ConcurrentHashMap<String, Boolean> IN_FLIGHT = new ConcurrentHashMap<>();
   private static final AtomicReference<Pending> PENDING = new AtomicReference<>();
   private static final AtomicBoolean FETCHING = new AtomicBoolean();

   private static volatile String loadedUser = "";
   private static volatile String url = "";
   private static volatile long lastFail;
   private static volatile boolean storeLoaded;

   private AccountAvatar() {
   }

   public static String url() {
      return url == null ? "" : url;
   }

   /** Called from the ClickGUI. Pulls the account avatar once per session/user. */
   public static void ensure(String username) {
      if (username == null || username.trim().isEmpty()) {
         return;
      }
      String user = username.trim();
      loadStore();
      if (!user.equalsIgnoreCase(loadedUser)) {
         loadedUser = user;
         url = "";
         PENDING.set(null);
         LOADED.clear();
      }
      if (!url.isEmpty() || System.currentTimeMillis() - lastFail < RETRY_MS) {
         return;
      }
      if (!FETCHING.compareAndSet(false, true)) {
         return;
      }
      Thread worker = new Thread(() -> {
         try {
            String avatar = resolve(user);
            if (avatar != null && !avatar.isEmpty()) {
               url = avatar;
               loadedUser = user;
               saveStore(user, avatar);
               load(avatar);
            } else {
               lastFail = System.currentTimeMillis();
            }
         } finally {
            FETCHING.set(false);
         }
      }, "wsamiaw-account-avatar-fetch");
      worker.setDaemon(true);
      worker.start();
   }

   private static String resolve(String username) {
      HttpURLConnection connection = null;
      try {
         String body = "{\"username\":\"" + escape(username) + "\",\"hwid\":\"" + LicenseVerifier.hwid()
            + "\",\"integrity\":\"" + ClientIntegrity.hash() + "\"}";
         connection = (HttpURLConnection)new URL(API).openConnection();
         connection.setRequestMethod("POST");
         connection.setConnectTimeout(6000);
         connection.setReadTimeout(8000);
         connection.setDoOutput(true);
         connection.setRequestProperty("Content-Type", "application/json");
         connection.setRequestProperty("Accept", "application/json");
         connection.setRequestProperty("User-Agent", "Wsamiaw/6.9.0");
         byte[] payload = body.getBytes(StandardCharsets.UTF_8);
         connection.setFixedLengthStreamingMode(payload.length);
         try (OutputStream out = connection.getOutputStream()) {
            out.write(payload);
         }
         StringBuilder response = new StringBuilder();
         try (BufferedReader reader = new BufferedReader(new InputStreamReader(
            connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) response.append(line);
         }
         JsonObject json = new JsonParser().parse(response.toString()).getAsJsonObject();
         if (!json.has("avatar") || json.get("avatar").isJsonNull()) {
            return null;
         }
         return json.get("avatar").getAsString();
      } catch (Exception e) {
         System.err.println("[wsamiaw] avatar resolve failed: " + e.getMessage());
         return null;
      } finally {
         if (connection != null) connection.disconnect();
      }
   }

   private static void loadStore() {
      if (storeLoaded) {
         return;
      }
      storeLoaded = true;
      try {
         File file = new File(System.getProperty("user.home", "."), ".wsamiaw/account-avatar.json");
         if (!file.isFile()) {
            return;
         }
         String text = new String(Files.readAllBytes(Paths.get(file.getPath())), StandardCharsets.UTF_8);
         JsonObject json = new JsonParser().parse(text).getAsJsonObject();
         if (json.has("username") && !json.get("username").isJsonNull()) {
            loadedUser = json.get("username").getAsString();
         }
         if (json.has("avatar") && !json.get("avatar").isJsonNull()) {
            url = json.get("avatar").getAsString();
         }
      } catch (Exception e) {
         System.err.println("[wsamiaw] avatar store read failed: " + e.getMessage());
      }
   }

   private static void saveStore(String username, String avatar) {
      try {
         File file = new File(System.getProperty("user.home", "."), ".wsamiaw/account-avatar.json");
         File parent = file.getParentFile();
         if (parent != null) parent.mkdirs();
         JsonObject json = new JsonObject();
         json.addProperty("username", username);
         json.addProperty("avatar", avatar);
         Files.write(Paths.get(file.getPath()), json.toString().getBytes(StandardCharsets.UTF_8));
      } catch (Exception e) {
         System.err.println("[wsamiaw] avatar store write failed: " + e.getMessage());
      }
   }

   private static String escape(String value) {
      return value.replace("\\", "\\\\").replace("\"", "\\\"");
   }

   public static void load(String target) {
      if (target == null || target.trim().isEmpty()) {
         return;
      }
      String imageUrl = target.trim();
      if (LOADED.containsKey(imageUrl) || IN_FLIGHT.putIfAbsent(imageUrl, Boolean.TRUE) != null) {
         return;
      }
      Thread worker = new Thread(() -> {
         HttpURLConnection connection = null;
         try {
            connection = (HttpURLConnection)new URL(imageUrl).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", "Wsamiaw/6.9.0");
            if (connection.getResponseCode() == 200) {
               BufferedImage image = ImageIO.read(connection.getInputStream());
               if (image != null) {
                  PENDING.set(new Pending(imageUrl, image));
               }
            }
         } catch (Exception e) {
            System.err.println("[wsamiaw] avatar image failed: " + e.getMessage());
         } finally {
            if (connection != null) connection.disconnect();
            IN_FLIGHT.remove(imageUrl);
         }
      }, "wsamiaw-account-avatar");
      worker.setDaemon(true);
      worker.start();
   }

   public static void tick() {
      Pending ready = PENDING.getAndSet(null);
      if (ready == null) {
         return;
      }
      try {
         NativeImage nativeImage = toNativeImage(ready.image);
         Identifier location = Identifier.fromNamespaceAndPath("minecraft", "wsamiaw/account_avatar");
         TextureResources resources = TextureResources.from2dImage(() -> location.toString(), nativeImage);
         nativeImage.close();
         Minecraft.getInstance().getTextureManager().registerProvider(location, new ExternalTextureProvider(resources));
         LOADED.put(ready.url, location);
      } catch (Exception e) {
         System.err.println("[wsamiaw] avatar texture failed: " + e.getMessage());
      }
   }

   public static Identifier texture(String target) {
      tick();
      if (target == null || target.trim().isEmpty()) {
         return null;
      }
      String imageUrl = target.trim();
      Identifier location = LOADED.get(imageUrl);
      if (location == null) {
         load(imageUrl);
      }
      return location;
   }

   private static NativeImage toNativeImage(BufferedImage image) {
      NativeImage nativeImage = new NativeImage(image.getWidth(), image.getHeight(), false);
      for (int y = 0; y < image.getHeight(); y++) {
         for (int x = 0; x < image.getWidth(); x++) {
            int argb = image.getRGB(x, y);
            int abgr = (argb & 0xFF00FF00) | (argb >> 16 & 0xFF) | ((argb & 0xFF) << 16);
            nativeImage.setPixelABGR(x, y, abgr);
         }
      }
      return nativeImage;
   }

   private record Pending(String url, BufferedImage image) {
   }
}
