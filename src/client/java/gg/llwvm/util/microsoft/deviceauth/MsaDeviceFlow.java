package gg.llwvm.util.microsoft.deviceauth;

import com.google.gson.JsonObject;
import gg.llwvm.util.microsoft.deviceauth.exceptions.ExceptionMicrosoftAuthorizationPending;
import gg.llwvm.util.microsoft.deviceauth.handlers.MsaResponseHandler;
import gg.llwvm.util.microsoft.deviceauth.response.MsaDeviceCode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.apache.http.NameValuePair;
import org.apache.http.client.HttpClient;
import org.apache.http.client.HttpResponseException;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.message.BasicNameValuePair;

public final class MsaDeviceFlow {
   private static final String SCOPE_TITLE_AUTH = "service::user.auth.xboxlive.com::MBI_SSL";
   private static final String CONNECT_URL = "https://login.live.com/oauth20_connect.srf";
   private static final String TOKEN_URL = "https://login.live.com/oauth20_token.srf";
   private final HttpClient httpClient;
   private final String clientId;
   private MsaDeviceCode msaDeviceCode;

   public MsaDeviceCode generateDeviceCode() throws IOException {
      List<NameValuePair> postData = Arrays.asList(
         new BasicNameValuePair("client_id", this.clientId),
         new BasicNameValuePair("response_type", "device_code"),
         new BasicNameValuePair("scope", "service::user.auth.xboxlive.com::MBI_SSL")
      );
      HttpPost httpPost = new HttpPost("https://login.live.com/oauth20_connect.srf");
      httpPost.setEntity(new UrlEncodedFormEntity(postData, StandardCharsets.UTF_8));
      JsonObject response = (JsonObject)this.httpClient.execute(httpPost, new MsaResponseHandler());
      return this.msaDeviceCode = new MsaDeviceCode(
         response.get("user_code").getAsString(),
         response.get("device_code").getAsString(),
         response.get("verification_uri").getAsString(),
         response.get("interval").getAsLong() * 1000L,
         System.currentTimeMillis() + response.get("expires_in").getAsLong() * 1000L
      );
   }

   public String getAccessToken() {
      return requestTokens().accessToken();
   }

   public DeviceTokens requestTokens() {
      if (this.msaDeviceCode == null) {
         throw new RuntimeException("MSA Device code hasn't been generated yet");
      }

      List<NameValuePair> content = Arrays.asList(
         new BasicNameValuePair("client_id", this.clientId),
         new BasicNameValuePair("device_code", this.msaDeviceCode.deviceCode()),
         new BasicNameValuePair("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
      );
      HttpPost httpPost = new HttpPost("https://login.live.com/oauth20_token.srf");
      httpPost.setEntity(new UrlEncodedFormEntity(content, StandardCharsets.UTF_8));

      try {
         JsonObject response = (JsonObject)this.httpClient.execute(httpPost, new MsaResponseHandler());
         if (response == null || !response.has("access_token")) {
            throw new RuntimeException("Microsoft token response had no access_token");
         }
         String accessToken = response.get("access_token").getAsString();
         String refreshToken = response.has("refresh_token") && !response.get("refresh_token").isJsonNull()
            ? response.get("refresh_token").getAsString()
            : null;
         return new DeviceTokens(accessToken, refreshToken);
      } catch (HttpResponseException exception) {
         // Apache's HttpResponseException prefixes the message with
         // "status code: 400, reason phrase: ", so startsWith() never matched
         // Microsoft's `authorization_pending` / `slow_down` errors.
         String message = exception.getMessage() == null ? "" : exception.getMessage();
         if (message.contains("authorization_pending") || message.contains("slow_down")) {
            // LlwvmAccounts sleeps `interval` and polls again; `slow_down`
            // means "keep waiting", not "sign-in failed".
            throw new ExceptionMicrosoftAuthorizationPending();
         }
         throw new RuntimeException(message.isEmpty() ? exception.toString() : message);
      } catch (ExceptionMicrosoftAuthorizationPending exception) {
         throw exception;
      } catch (Exception exception) {
         throw new RuntimeException(exception);
      }
   }

   public MsaDeviceCode getMsaDeviceCode() {
      if (this.msaDeviceCode == null) {
         throw new RuntimeException("MSA Device code hasn't been generated yet");
      } else {
         return this.msaDeviceCode;
      }
   }

   MsaDeviceFlow(HttpClient httpClient, String clientId, MsaDeviceCode msaDeviceCode) {
      this.httpClient = httpClient;
      this.clientId = clientId;
      this.msaDeviceCode = msaDeviceCode;
   }

   public record DeviceTokens(String accessToken, String refreshToken) {
   }

   public static MsaDeviceFlow.MsaDeviceFlowBuilder builder() {
      return new MsaDeviceFlow.MsaDeviceFlowBuilder();
   }

   public static class MsaDeviceFlowBuilder {
      private HttpClient httpClient;
      private String clientId;
      private MsaDeviceCode msaDeviceCode;

      MsaDeviceFlowBuilder() {
      }

      public MsaDeviceFlow.MsaDeviceFlowBuilder httpClient(HttpClient httpClient) {
         this.httpClient = httpClient;
         return this;
      }

      public MsaDeviceFlow.MsaDeviceFlowBuilder clientId(String clientId) {
         this.clientId = clientId;
         return this;
      }

      public MsaDeviceFlow.MsaDeviceFlowBuilder msaDeviceCode(MsaDeviceCode msaDeviceCode) {
         this.msaDeviceCode = msaDeviceCode;
         return this;
      }

      public MsaDeviceFlow build() {
         return new MsaDeviceFlow(this.httpClient, this.clientId, this.msaDeviceCode);
      }

      @Override
      public String toString() {
         return "MsaDeviceFlow.MsaDeviceFlowBuilder(httpClient="
            + this.httpClient
            + ", clientId="
            + this.clientId
            + ", msaDeviceCode="
            + this.msaDeviceCode
            + ")";
      }
   }
}
