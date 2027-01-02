package gg.llwvm.util.microsoft;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import javax.net.ssl.HttpsURLConnection;
import org.apache.commons.io.IOUtils;

public class MicrosoftLogin {
   private static final Gson GSON = new Gson();
   private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36";
   private static final String CLIENT_ID = "e910d9e1-0b83-4979-8421-17f077f7df96";
   private static final String CLIENT_SECRET = "hgr8Q~gm0ltuEPNPqv6Nx4.LyPlBdtDMY5dkoag~";
   private static final int PORT = 1488;

   public static String postExternal(String url, String post, boolean json) {
      try {
         HttpsURLConnection connection = (HttpsURLConnection)new URL(url).openConnection();
         connection.addRequestProperty(
            "User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/102.0.0.0 Safari/537.36"
         );
         connection.setRequestMethod("POST");
         connection.setDoOutput(true);
         byte[] out = post.getBytes(StandardCharsets.UTF_8);
         int length = out.length;
         connection.setFixedLengthStreamingMode(length);
         connection.addRequestProperty("Content-Type", json ? "application/json" : "application/x-www-form-urlencoded; charset=UTF-8");
         connection.addRequestProperty("Accept", "application/json");
         connection.connect();

         try (OutputStream os = connection.getOutputStream()) {
            os.write(out);
         }

         int responseCode = connection.getResponseCode();
         InputStream stream = responseCode / 100 != 2 && responseCode / 100 != 3 ? connection.getErrorStream() : connection.getInputStream();
         if (stream == null) {
            System.err.println(responseCode + ": " + url);
            System.out.println(IOUtils.toString(connection.getInputStream()));
            return null;
         }

         BufferedReader reader = new BufferedReader(new InputStreamReader(stream));
         StringBuilder response = new StringBuilder();

         String lineBuffer;
         while ((lineBuffer = reader.readLine()) != null) {
            response.append(lineBuffer);
         }

         reader.close();
         return response.toString();
      } catch (Exception e) {
         e.printStackTrace();
         return null;
      }
   }

   public static String getBearerResponse(String url, String bearer) {
      try {
         HttpsURLConnection connection = (HttpsURLConnection)new URL(url).openConnection();
         connection.addRequestProperty(
            "User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/102.0.0.0 Safari/537.36"
         );
         connection.addRequestProperty("Accept", "application/json");
         connection.addRequestProperty("Authorization", "Bearer " + bearer);
         if (connection.getResponseCode() == 200) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            StringBuilder response = new StringBuilder();

            String lineBuffer;
            while ((lineBuffer = reader.readLine()) != null) {
               response.append(lineBuffer);
            }

            return response.toString();
         } else {
            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getErrorStream()));
            StringBuilder response = new StringBuilder();

            String lineBuffer;
            while ((lineBuffer = reader.readLine()) != null) {
               response.append(lineBuffer);
            }

            return response.toString();
         }
      } catch (Exception e) {
         return null;
      }
   }

   private static String buildCookieHeader(List<MicrosoftLogin.Cookie> cookies) {
      StringBuilder sb = new StringBuilder();

      for (MicrosoftLogin.Cookie cookie : cookies) {
         if (sb.length() > 0) {
            sb.append("; ");
         }
         sb.append(cookie.toString().trim());
      }

      return sb.toString();
   }

   /**
    * Reads Netscape cookies.txt exports. Handles UTF-8 BOM, CRLF, comments,
    * {@code #HttpOnly_} prefixes, empty cookie values and multiple cookies.
    */
   static List<MicrosoftLogin.Cookie> parseCookieFile(File cookieFile) throws Exception {
      if (cookieFile == null || !cookieFile.isFile()) {
         throw new CookieLoginException("Cookie file not found");
      }
      String text = new String(Files.readAllBytes(cookieFile.toPath()), StandardCharsets.UTF_8);
      if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
         text = text.substring(1);
      }
      List<MicrosoftLogin.Cookie> cookies = new ArrayList<>();
      for (String rawLine : text.split("\\R")) {
         String line = rawLine.endsWith("\r") ? rawLine.substring(0, rawLine.length() - 1) : rawLine;
         if (line.isEmpty()) {
            continue;
         }
         boolean httpOnly = line.startsWith("#HttpOnly_");
         if (line.startsWith("#") && !httpOnly) {
            continue;
         }
         if (httpOnly) {
            line = line.substring("#HttpOnly_".length());
         }
         String[] parts = line.split("\t", 7);
         if (parts.length < 7) {
            continue;
         }
         String site = parts[0].trim();
         String name = parts[5].trim();
         String value = parts[6];
         if (name.isEmpty() || !isLiveDomain(site)) {
            continue;
         }
         cookies.add(new MicrosoftLogin.Cookie(site, name, value));
      }
      return cookies;
   }

   private static boolean isLiveDomain(String site) {
      if (site == null) {
         return false;
      }
      String domain = site.trim().toLowerCase(java.util.Locale.ROOT);
      while (domain.startsWith(".")) {
         domain = domain.substring(1);
      }
      return domain.equals("live.com") || domain.endsWith(".live.com");
   }

   public static MicrosoftLogin.LoginData cookieLogIn(File cookieFile) throws Exception {
      List<MicrosoftLogin.Cookie> cookies = parseCookieFile(cookieFile);
      if (cookies.isEmpty()) {
         throw new CookieLoginException("No live.com cookies found in this file");
      }
      String cookie = buildCookieHeader(cookies);
      HttpClient client = HttpClient.newBuilder().followRedirects(Redirect.NEVER).build();
      HttpRequest request = HttpRequest.newBuilder()
         .uri(
            new URI(
               "https://sisu.xboxlive.com/connect/XboxLive/?state=login&cobrandId=8058f65d-ce06-4c30-9559-473c9275a65d&tid=896928775&ru=https%3A%2F%2Fwww.minecraft.net%2Fen-us%2Flogin&aid=1142970254"
            )
         )
         .GET()
         .header("Accept", "*/*")
         .header("Accept-Encoding", "niggas")
         .header("Accept-Language", "en-US,en;q=0.9")
         .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36")
         .build();
      HttpResponse<String> response = client.send(request, BodyHandlers.ofString());
      Optional<String> optionalLocation = response.headers().firstValue("Location");
      if (optionalLocation.isEmpty()) {
         throw new CookieLoginException("Failed to log in (invalid location header)");
      }

      HttpRequest request1 = HttpRequest.newBuilder()
         .uri(new URI(optionalLocation.get().replace(" ", "%20")))
         .GET()
         .header("Accept", "*/*")
         .header("Accept-Encoding", "niggas")
         .header("Accept-Language", "en-US,en;q=0.9")
         .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36")
         .header("Cookie", cookie)
         .build();
      HttpResponse<String> response1 = client.send(request1, BodyHandlers.ofString());
      Optional<String> optionalLocation1 = response1.headers().firstValue("Location");
      if (optionalLocation1.isEmpty()) {
         throw new CookieLoginException("Account is either invalid or has 2fa");
      }

      HttpRequest request2 = HttpRequest.newBuilder()
         .uri(new URI(optionalLocation1.get().replace(" ", "%20")))
         .GET()
         .header("Accept", "*/*")
         .header("Accept-Encoding", "niggas")
         .header("Accept-Language", "en-US,en;q=0.9")
         .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36")
         .header("Cookie", cookie)
         .build();
      HttpResponse<String> response2 = client.send(request2, BodyHandlers.ofString());
      Optional<String> optionalLocation2 = response2.headers().firstValue("Location");
      if (optionalLocation2.isEmpty()) {
         throw new CookieLoginException("xbox is either jewish or one of the request failed");
      }

      String location2 = optionalLocation2.get();
      if (!location2.contains("accessToken=")) {
         throw new CookieLoginException("habibi the code is no work");
      }

      String accessToken = location2.substring(location2.indexOf("accessToken=") + "accessToken=".length());
      int tokenEnd = accessToken.indexOf('&');
      if (tokenEnd >= 0) {
         accessToken = accessToken.substring(0, tokenEnd);
      }
      if (accessToken.indexOf('%') >= 0) {
         accessToken = java.net.URLDecoder.decode(accessToken.replace("+", "%2B"), StandardCharsets.UTF_8);
      }
      byte[] decodedToken;
      try {
         decodedToken = Base64.getDecoder().decode(accessToken);
      } catch (IllegalArgumentException e) {
         decodedToken = Base64.getUrlDecoder().decode(accessToken);
      }
      String decodedAccessToken = new String(decodedToken, StandardCharsets.UTF_8);
      JsonParser parser = new JsonParser();

      for (JsonElement datum : parser.parse(decodedAccessToken).getAsJsonArray()) {
         JsonObject object = datum.getAsJsonObject();
         String item1 = object.get("Item1").getAsString();
         if (item1.equals("rp://api.minecraftservices.com/")) {
            JsonObject item2 = object.get("Item2").getAsJsonObject();
            String token = item2.get("Token").getAsString();
            String uhs = item2.get("DisplayClaims").getAsJsonObject().get("xui").getAsJsonArray().get(0).getAsJsonObject().get("uhs").getAsString();
            String builtXbl = "XBL3.0 x=" + uhs + ";" + token;
            MicrosoftLogin.LoginWithXboxPayload payload = new MicrosoftLogin.LoginWithXboxPayload(builtXbl, true);
            HttpRequest logInWithXboxRequest = HttpRequest.newBuilder()
               .uri(new URI("https://api.minecraftservices.com/authentication/login_with_xbox"))
               .header("Content-Type", "application/json")
               .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36")
               .POST(BodyPublishers.ofString(GSON.toJson(payload)))
               .build();
            HttpResponse<String> logInWithXboxResponse = client.send(logInWithXboxRequest, BodyHandlers.ofString());
            MicrosoftLogin.LoginWithXboxResponse parsedLoginWithXboxResponse = (MicrosoftLogin.LoginWithXboxResponse)GSON.fromJson(
               logInWithXboxResponse.body(), MicrosoftLogin.LoginWithXboxResponse.class
            );
            HttpRequest gameOwnershipRequest = HttpRequest.newBuilder()
               .uri(new URI("https://api.minecraftservices.com/entitlements/mcstore"))
               .header("Authorization", parsedLoginWithXboxResponse.tokenType + " " + parsedLoginWithXboxResponse.accessToken)
               .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36")
               .GET()
               .build();
            MicrosoftLogin.GameOwnershipResponse gameOwnershipResponse = (MicrosoftLogin.GameOwnershipResponse)GSON.fromJson(
               client.send(gameOwnershipRequest, BodyHandlers.ofString()).body(), MicrosoftLogin.GameOwnershipResponse.class
            );
            if (!gameOwnershipResponse.hasGameOwnership()) {
               throw new CookieLoginException("Account doesn't own Minecraft");
            }

            HttpRequest profileRequest = HttpRequest.newBuilder()
               .uri(new URI("https://api.minecraftservices.com/minecraft/profile"))
               .header("Authorization", parsedLoginWithXboxResponse.tokenType + " " + parsedLoginWithXboxResponse.accessToken)
               .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36")
               .GET()
               .build();
            HttpResponse<String> profileResponse = client.send(profileRequest, BodyHandlers.ofString());
            MicrosoftLogin.ProfileResponse parsedProfileResponse = (MicrosoftLogin.ProfileResponse)GSON.fromJson(
               profileResponse.body(), MicrosoftLogin.ProfileResponse.class
            );
            return new MicrosoftLogin.LoginData(parsedLoginWithXboxResponse.accessToken, null, parsedProfileResponse.id, parsedProfileResponse.name);
         }
      }

      throw new CookieLoginException("could not get minecraftservices token");
   }

   public static MicrosoftLogin.LoginData logInByAccessToken(String accessToken) {
      MicrosoftLogin.XblXstsResponse xblRes = (MicrosoftLogin.XblXstsResponse)GSON.fromJson(
         postExternal(
            "https://user.auth.xboxlive.com/user/authenticate",
            "{\"Properties\":{\"AuthMethod\":\"RPS\",\"SiteName\":\"user.auth.xboxlive.com\",\"RpsTicket\":\"t="
               + accessToken
               + "\"},\"RelyingParty\":\"http://auth.xboxlive.com\",\"TokenType\":\"JWT\"}",
            true
         ),
         MicrosoftLogin.XblXstsResponse.class
      );
      if (xblRes == null) {
         throw new RuntimeException("No xbox account");
      } else {
         MicrosoftLogin.XblXstsResponse xstsRes = (MicrosoftLogin.XblXstsResponse)GSON.fromJson(
            postExternal(
               "https://xsts.auth.xboxlive.com/xsts/authorize",
               "{\"Properties\":{\"SandboxId\":\"RETAIL\",\"UserTokens\":[\""
                  + xblRes.Token
                  + "\"]},\"RelyingParty\":\"rp://api.minecraftservices.com/\",\"TokenType\":\"JWT\"}",
               true
            ),
            MicrosoftLogin.XblXstsResponse.class
         );
         if (xstsRes == null) {
            throw new RuntimeException("Account is banned from Xbox");
         } else {
            MicrosoftLogin.McResponse mcRes = (MicrosoftLogin.McResponse)GSON.fromJson(
               postExternal(
                  "https://api.minecraftservices.com/authentication/login_with_xbox",
                  "{\"identityToken\":\"XBL3.0 x=" + xblRes.DisplayClaims.xui[0].uhs + ";" + xstsRes.Token + "\"}",
                  true
               ),
               MicrosoftLogin.McResponse.class
            );
            if (mcRes == null) {
               System.err.println("mcres null");
               return new MicrosoftLogin.LoginData();
            } else {
               MicrosoftLogin.ProfileResponse profileRes = (MicrosoftLogin.ProfileResponse)GSON.fromJson(
                  getBearerResponse("https://api.minecraftservices.com/minecraft/profile", mcRes.access_token), MicrosoftLogin.ProfileResponse.class
               );
               if (profileRes == null) {
                  System.err.println("profile res null");
                  return new MicrosoftLogin.LoginData();
               } else {
                  return new MicrosoftLogin.LoginData(mcRes.access_token, null, profileRes.id, profileRes.name);
               }
            }
         }
      }
   }

   /** A raw Minecraft access token (MCA `eyJ...`); validates profile without an XBL exchange. */
   public static MicrosoftLogin.LoginData logInByMinecraftToken(String mcToken) {
      MicrosoftLogin.ProfileResponse profileRes = (MicrosoftLogin.ProfileResponse)GSON.fromJson(
         getBearerResponse("https://api.minecraftservices.com/minecraft/profile", mcToken), MicrosoftLogin.ProfileResponse.class
      );
      if (profileRes == null || profileRes.id == null || profileRes.name == null) {
         return new MicrosoftLogin.LoginData();
      }

      return new MicrosoftLogin.LoginData(mcToken, null, profileRes.id, profileRes.name);
   }

   public static class Cookie {
      private final String site;
      private final String name;
      private final String value;

      public Cookie(String site, String name, String value) {
         this.site = site;
         this.name = name;
         this.value = value;
      }

      @Override
      public String toString() {
         return this.name + "=" + this.value;
      }
   }

   private static class GameOwnershipResponse {
      @SerializedName("items")
      private MicrosoftLogin.GameOwnershipResponse.Item[] items;

      private boolean hasGameOwnership() {
         return Arrays.stream(this.items).anyMatch(item -> item.name.equals("product_minecraft"))
            && Arrays.stream(this.items).anyMatch(item -> item.name.equals("game_minecraft"));
      }

      private static class Item {
         @SerializedName("name")
         private String name;
      }
   }

   public static class LoginData {
      public String mcToken;
      public String newRefreshToken;
      public String uuid;
      public String username;

      public LoginData() {
      }

      public LoginData(String mcToken, String newRefreshToken, String uuid, String username) {
         this.mcToken = mcToken;
         this.newRefreshToken = newRefreshToken;
         this.uuid = uuid;
         this.username = username;
      }

      public boolean isGood() {
         return this.mcToken != null;
      }
   }

   private static class LoginWithXboxPayload {
      @SerializedName("identityToken")
      private String identityToken;
      @SerializedName("ensureLegacyEnabled")
      private boolean ensureLegacyEnabled;

      public LoginWithXboxPayload(String identityToken, boolean ensureLegacyEnabled) {
         this.identityToken = identityToken;
         this.ensureLegacyEnabled = ensureLegacyEnabled;
      }
   }

   private static class LoginWithXboxResponse {
      @SerializedName("username")
      private String username;
      @SerializedName("access_token")
      private String accessToken;
      @SerializedName("token_type")
      private String tokenType;
   }

   private static class McResponse {
      @SerializedName("access_token")
      public String access_token;
   }

   private static class ProfileResponse {
      @SerializedName("id")
      private String id;
      @SerializedName("name")
      private String name;
   }

   private static class XblXstsResponse {
      @SerializedName("Token")
      public String Token;
      @SerializedName("DisplayClaims")
      public MicrosoftLogin.XblXstsResponse.DisplayClaims DisplayClaims;

      private static class DisplayClaims {
         @SerializedName("xui")
         private MicrosoftLogin.XblXstsResponse.DisplayClaims.Claim[] xui;

         private static class Claim {
            @SerializedName("uhs")
            private String uhs;
         }
      }
   }
}
