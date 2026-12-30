package gg.llwvm.util.microsoft;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/**
 * Localts / Microsoft OAuth refresh tokens ({@code M.C...}). A refresh token
 * is NOT a Minecraft {@code accessToken}; it must be exchanged at
 * {@code login.live.com/oauth20_token.srf} for an MSA token, which
 * {@link MicrosoftLogin#logInByAccessToken(String)} then runs through
 * XBL -> XSTS -> {@code login_with_xbox}. Secrets are never logged.
 */
public final class MicrosoftRefreshToken {
   public static final String CLIENT_ID = "00000000402b5328";
   public static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
   public static final String REDIRECT_URI = "https://login.live.com/oauth20_desktop.srf";

   private static final Gson GSON = new Gson();
   private static final HttpClient HTTP = HttpClient.newHttpClient();

   private MicrosoftRefreshToken() {
   }

   public static boolean looksLikeRefreshToken(String token) {
      return token != null && (token.startsWith("M.C") || token.startsWith("M.") || token.startsWith("0."));
   }

   /** Returns the fresh Microsoft access token and the rotated refresh token when Microsoft sends one. */
   public static MsaTokens refreshToMsaTokens(String refreshToken) throws Exception {
      String body = form(
         "client_id", CLIENT_ID,
         "grant_type", "refresh_token",
         "refresh_token", refreshToken,
         "redirect_uri", REDIRECT_URI,
         "scope", SCOPE
      );

      HttpRequest request = HttpRequest.newBuilder()
         .uri(URI.create("https://login.live.com/oauth20_token.srf"))
         .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
         .header("Accept", "application/json")
         .POST(HttpRequest.BodyPublishers.ofString(body))
         .build();

      HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() != 200) {
         throw new IllegalStateException("Microsoft refresh rejected (HTTP " + response.statusCode() + "): "
            + sanitize(response.body(), refreshToken));
      }

      JsonObject json = GSON.fromJson(response.body(), JsonObject.class);
      if (json == null || !json.has("access_token")) {
         throw new IllegalStateException("Microsoft refresh returned no access_token");
      }

      String accessToken = json.get("access_token").getAsString();
      String rotatedRefreshToken = json.has("refresh_token") && !json.get("refresh_token").isJsonNull()
         ? json.get("refresh_token").getAsString()
         : null;
      return new MsaTokens(accessToken, rotatedRefreshToken);
   }

   /** Backwards-compatible access-token-only refresh. */
   public static String refreshToMsa(String refreshToken) throws Exception {
      return refreshToMsaTokens(refreshToken).accessToken();
   }

   public record MsaTokens(String accessToken, String refreshToken) {
   }

   private static String form(String... pairs) {
      StringBuilder out = new StringBuilder();
      for (int i = 0; i + 1 < pairs.length; i += 2) {
         if (out.length() > 0) out.append('&');
         out.append(URLEncoder.encode(pairs[i], StandardCharsets.UTF_8))
            .append('=')
            .append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8));
      }

      return out.toString();
   }

   private static String sanitize(String message, String secret) {
      if (message == null) return "";
      String trimmed = message.length() > 200 ? message.substring(0, 200) : message;
      return secret == null || secret.isEmpty() ? trimmed : trimmed.replace(secret, "<redacted>");
   }
}
