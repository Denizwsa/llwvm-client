package wsa.llwvm.util;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Local record of the server-verified dashboard username. */
public final class LicenseStore {
    private static volatile String name = "";
    private static volatile boolean loaded;

    private LicenseStore() {
    }

    public static File file() {
       String home = System.getProperty("user.home", ".");
       return new File(home, ".wsamiaw/license.json");
    }

    public static synchronized void load() {
       if (loaded) return;
       loaded = true;
       try {
          File f = file();
          if (f.isFile()) {
             String s = new String(Files.readAllBytes(Paths.get(f.getPath())), StandardCharsets.UTF_8);
             String v = extract(s, "username");
             if (v != null && !v.trim().isEmpty()) name = v.trim();
          }
       } catch (Throwable ignored) {
       }
    }

    public static synchronized void save(String username) {
       name = username == null ? "" : username.trim();
       loaded = true;
       try {
          File f = file();
          File parent = f.getParentFile();
          if (parent != null) parent.mkdirs();
          String json = "{\"username\":\"" + escape(name) + "\",\"hwid\":\"" + escape(LicenseVerifier.hwid()) + "\"}";
          Files.write(Paths.get(f.getPath()), json.getBytes(StandardCharsets.UTF_8));
       } catch (Throwable ignored) {
       }
    }

    public static String username() {
       load();
       return name == null ? "" : name;
    }

    public static boolean hasLicense() {
       load();
       return name != null && !name.trim().isEmpty();
    }

    private static String extract(String json, String field) {
       try {
          String marker = "\"" + field + "\"";
          int i = json.indexOf(marker);
          if (i < 0) return null;
          i = json.indexOf(':', i + marker.length());
          if (i < 0) return null;
          i = json.indexOf('"', i + 1);
          if (i < 0) return null;
          int e = json.indexOf('"', i + 1);
          return e < 0 ? null : json.substring(i + 1, e);
       } catch (Throwable t) {
          return null;
       }
    }

    private static String escape(String s) {
       return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
