package wsa.llwvm.util;

import java.io.InputStream;
import java.security.MessageDigest;

/**
 * Detects byte-level tampering of the license gate. Hashes the guarded classes
 * from the running jar and sends the digest with every login. The server holds
 * the expected digest, so flipping a boolean in a decompiler changes the hash
 * and the login is refused.
 */
public final class ClientIntegrity {
   private static final String[] GUARDED = {
      "wsa/llwvm/game/ui/clickgui/wsamiaw/LicenseScreen.class",
      "wsa/llwvm/util/LicenseVerifier.class",
      "wsa/llwvm/util/LicenseStore.class",
      "wsa/llwvm/WsamiawClient.class"
   };

   private ClientIntegrity() {
   }

   public static String hash() {
      try {
         MessageDigest md = MessageDigest.getInstance("SHA-256");
         ClassLoader cl = ClientIntegrity.class.getClassLoader();
         for (String path : GUARDED) {
            try (InputStream in = cl.getResourceAsStream(path)) {
               if (in == null) return "";
               md.update(in.readAllBytes());
            }
         }
         StringBuilder hex = new StringBuilder(64);
         for (byte b : md.digest()) hex.append(String.format("%02x", b));
         return hex.toString();
      } catch (Throwable ignored) {
         return "";
      }
   }
}
