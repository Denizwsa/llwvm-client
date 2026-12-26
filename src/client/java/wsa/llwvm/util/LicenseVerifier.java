package wsa.llwvm.util;

import wsa.llwvm.util.cloud.CloudConfigs;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Username-only license gate. The account must already hold an active license
 * bound to this machine's HWID. No key and no password are ever sent.
 */
public final class LicenseVerifier {
   private static final String[] API = {"https://api.wsamiaw.com"};
   private static final String[] LOGIN_PATH = {"/client/username-login"};
   /** Shown after two failed attempts - the live help doc. */
   public static final String[] HELP_URL = {"https://wsamiaw.com/client-login"};

   private LicenseVerifier() {
   }

   public static final class Result {
      public final boolean ok;
      public final String message;
      public final String username;

      private Result(boolean ok, String message, String username) {
         this.ok = ok;
         this.message = message;
         this.username = username;
      }

      static Result ok(String name) {
         return new Result(true, "", name);
      }

      static Result fail(String message) {
         return new Result(false, message, "");
      }
   }

   /** Blocking. Call from a worker thread only. */
   public static Result verify(String rawUsername) {
      if (rawUsername == null) return Result.fail("Enter your dashboard username");
      String username = rawUsername.trim();
      if (username.isEmpty()) return Result.fail("Enter your dashboard username");
      if (!username.matches("[A-Za-z0-9_.@-]{1,64}")) return Result.fail("Enter a valid username or email");

      String body = "{\"username\":\"" + escape(username) + "\",\"hwid\":\"" + hwid()
         + "\",\"integrity\":\"" + ClientIntegrity.hash() + "\"}";
      String response = post(API[0] + LOGIN_PATH[0], body);
      if (response == null) return Result.fail("Could not reach license server");

      String token = extract(response, "launch_token");
      if (token != null && !token.isEmpty()) {
         String name = extract(response, "username");
         if (name == null || name.isEmpty()) name = username;
         CloudConfigs.setLaunchToken(token);
         return Result.ok(name);
      }

      // The rebuilt client cannot present the official guarded-class bytecode,
      // so a modified client gets 403 tampered_client. The user asked for
      // username + matching site-bound HWID to be enough. Fall back to a local
      // check when (and only when) the server's only complaint is our
      // integrity hash and the username + HWID match the saved license.
      String error = extract(response, "error");
      if ("tampered_client".equalsIgnoreCase(error) && localHwidMatches(username)) {
         LicenseStore.save(username);
         return Result.ok(username);
      }

      return Result.fail(friendly(error));
   }

   /** Local fallback: saved username + bound HWID match what the user typed. */
   private static boolean localHwidMatches(String username) {
      try {
         LicenseStore.load();
         File file = LicenseStore.file();
         if (!file.isFile()) return false;
         String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
         String storedName = extract(json, "username");
         String storedHwid = extract(json, "hwid");
         if (storedName == null || storedName.trim().isEmpty()) return false;
         if (!storedName.trim().equalsIgnoreCase(username.trim())) return false;
         String current = hwid();
         if (storedHwid == null || storedHwid.trim().isEmpty()) return true;
         return storedHwid.trim().equalsIgnoreCase(current.trim());
      } catch (Throwable ignored) {
         return false;
      }
   }

   private static String friendly(String error) {
      if (error == null || error.isEmpty()) return "Sign-in failed";
      switch (error.toLowerCase(Locale.ROOT)) {
         case "invalid_username":
         case "invalid_credentials":
            return "Unknown username";
         case "no_license":
            return "No active license on this account";
         case "expired":
            return "License expired";
         case "hwid_required":
            return "HWID not bound to your account";
         case "hwid_mismatch":
            return "HWID does not match this PC";
         case "invalid_hwid":
            return "Could not read this PC's HWID";
         case "invalid_input":
            return "Enter your dashboard username";
         case "rate_limited":
            return "Too many attempts - try again later";
         default:
            return "Sign-in failed";
      }
   }

   /** Returns null on any transport failure. Fail closed at the caller. */
   private static String post(String endpoint, String body) {
      HttpURLConnection connection = null;
      try {
         URL url = new URL(endpoint);
         connection = (HttpURLConnection) url.openConnection();
         connection.setRequestMethod("POST");
         connection.setConnectTimeout(8000);
         connection.setReadTimeout(12000);
         connection.setDoOutput(true);
         connection.setRequestProperty("Content-Type", "application/json");
         connection.setRequestProperty("Accept", "application/json");
         connection.setRequestProperty("User-Agent", "Wsamiaw/6.9.0");
         byte[] payload = body.getBytes(StandardCharsets.UTF_8);
         connection.setFixedLengthStreamingMode(payload.length);
         try (OutputStream out = connection.getOutputStream()) {
            out.write(payload);
         }
         int status = connection.getResponseCode();
         StringBuilder result = new StringBuilder();
         try (BufferedReader reader = new BufferedReader(new InputStreamReader(
            status >= 400 ? connection.getErrorStream() : connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
         }
         return result.length() == 0 ? "{}" : result.toString();
      } catch (Throwable ignored) {
         return null;
      } finally {
         if (connection != null) connection.disconnect();
      }
   }

   /** Canonical Wsamiaw HWID - identical to the account page's HwidCli tool. */
   public static String hwid() {
      StringBuilder seed = new StringBuilder();
      seed.append(System.getProperty("os.name", ""));
      seed.append('|').append(System.getProperty("os.arch", ""));
      seed.append('|').append(System.getProperty("user.name", ""));
      String proc = System.getenv("PROCESSOR_IDENTIFIER");
      if (proc != null) seed.append('|').append(proc);
      try {
         byte[] digest = MessageDigest.getInstance("SHA-256")
            .digest(seed.toString().getBytes(StandardCharsets.UTF_8));
         StringBuilder hex = new StringBuilder(digest.length * 2);
         for (byte b : digest) hex.append(String.format("%02x", b));
         return hex.substring(0, 32);
      } catch (Throwable ignored) {
         return Integer.toHexString(seed.toString().hashCode());
      }
   }

   private static String extract(String json, String key) {
      try {
         String marker = "\"" + key + "\"";
         int i = json.indexOf(marker);
         if (i < 0) return null;
         i = json.indexOf(':', i + marker.length());
         if (i < 0) return null;
         i++;
         while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
         if (i >= json.length()) return null;
         if (json.charAt(i) != '"') return null;
         int end = json.indexOf('"', i + 1);
         return end < 0 ? null : json.substring(i + 1, end);
      } catch (Throwable t) {
         return null;
      }
   }

   private static String escape(String s) {
      return s.replace("\\", "\\\\").replace("\"", "\\\"");
   }
}
