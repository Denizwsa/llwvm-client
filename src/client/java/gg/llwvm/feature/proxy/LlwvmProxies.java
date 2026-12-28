package gg.llwvm.feature.proxy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent proxy list and active route selection stored in llwvm/proxies.json. */
public final class LlwvmProxies {
   public static final String DEFAULT_TEST_TARGET = "mc.hypixel.net:25565";

   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final List<ProxyEntry> ENTRIES = new ArrayList<>();
   private static String activeId;
   private static boolean enabled;
   private static String testTarget = DEFAULT_TEST_TARGET;
   private static boolean loaded;

   private LlwvmProxies() {
   }

   private static final class Data {
      List<ProxyEntry> proxies;
      String activeId;
      boolean enabled;
      String testTarget;
   }

   private static File file() {
      return new File(Path.of("llwvm").toFile(), "proxies.json");
   }

   private static synchronized void ensureLoaded() {
      if (loaded)
         return;
      loaded = true;

      try (Reader reader = new FileReader(file())) {
         Data data = GSON.fromJson(reader, Data.class);
         if (data != null) {
            if (data.proxies != null) {
               for (ProxyEntry entry : data.proxies) {
                  if (entry == null)
                     continue;
                  entry.type = ProxyEntry.normalizeType(entry.type);
                  entry.username = entry.username == null ? "" : entry.username;
                  entry.password = entry.password == null ? "" : entry.password;
                  if (entry.id == null || entry.id.isBlank())
                     entry.id = UUID.randomUUID().toString();
                  if (entry.isValid() && ENTRIES.stream().noneMatch(e -> e.id.equals(entry.id)))
                     ENTRIES.add(entry);
               }
            }
            activeId = data.activeId;
            enabled = data.enabled;
            if (data.testTarget != null && !data.testTarget.isBlank())
               testTarget = data.testTarget.trim();
         }
      } catch (Exception ignored) {
      }

      if (activeId != null && ENTRIES.stream().noneMatch(e -> e.id.equals(activeId))) {
         activeId = null;
         enabled = false;
      }
   }

   public static synchronized List<ProxyEntry> all() {
      ensureLoaded();
      List<ProxyEntry> out = new ArrayList<>(ENTRIES.size());
      for (ProxyEntry entry : ENTRIES)
         out.add(entry.copy());
      return out;
   }

   public static synchronized boolean isEnabled() {
      ensureLoaded();
      return enabled;
   }

   public static synchronized String activeId() {
      ensureLoaded();
      return activeId;
   }

   /** Selected proxy whether routing is currently enabled or not. */
   public static synchronized ProxyEntry selected() {
      ensureLoaded();
      if (activeId == null)
         return null;
      for (ProxyEntry entry : ENTRIES)
         if (entry.id.equals(activeId))
            return entry.copy();
      return null;
   }

   /** Active proxy used for routing, or null for a direct connection. */
   public static synchronized ProxyEntry active() {
      ensureLoaded();
      if (!enabled || activeId == null)
         return null;
      for (ProxyEntry entry : ENTRIES)
         if (entry.id.equals(activeId))
            return entry.copy();
      return null;
   }

   public static synchronized boolean isActive(String id) {
      ensureLoaded();
      return enabled && activeId != null && activeId.equals(id);
   }

   public static synchronized void setEnabled(boolean on) {
      ensureLoaded();
      if (on && activeId == null && !ENTRIES.isEmpty())
         activeId = ENTRIES.get(0).id;
      enabled = on;
      save();
   }

   /** Flip routing through the given proxy (on -> activates it, active -> pauses). */
   public static synchronized void toggleActive(String id) {
      ensureLoaded();
      if (id == null)
         return;
      if (enabled && id.equals(activeId)) {
         enabled = false;
      } else if (ENTRIES.stream().anyMatch(e -> e.id.equals(id))) {
         activeId = id;
         enabled = true;
      }
      save();
   }

   public static synchronized void add(ProxyEntry entry) {
      ensureLoaded();
      if (entry == null || !entry.isValid())
         return;
      ENTRIES.add(entry.copy());
      save();
   }

   public static synchronized void update(ProxyEntry entry) {
      ensureLoaded();
      if (entry == null || !entry.isValid())
         return;
      for (int i = 0; i < ENTRIES.size(); i++) {
         if (ENTRIES.get(i).id.equals(entry.id)) {
            ENTRIES.set(i, entry.copy());
            break;
         }
      }
      save();
   }

   public static synchronized void remove(String id) {
      ensureLoaded();
      if (id == null)
         return;
      boolean wasActive = id.equals(activeId);
      ENTRIES.removeIf(e -> e.id.equals(id));
      if (wasActive) {
         activeId = null;
         enabled = false;
      }
      ProxyChecker.clear(id);
      save();
   }

   public static synchronized String testTarget() {
      ensureLoaded();
      return testTarget == null || testTarget.isBlank() ? DEFAULT_TEST_TARGET : testTarget;
   }

   public static synchronized void setTestTarget(String value) {
      ensureLoaded();
      String v = value == null ? "" : value.trim();
      if (v.isEmpty())
         v = DEFAULT_TEST_TARGET;
      if (!v.equals(testTarget)) {
         testTarget = v;
         save();
      }
   }

   private static synchronized void save() {
      try {
         File target = file();
         File parent = target.getParentFile();
         if (parent != null)
            parent.mkdirs();
         Data data = new Data();
         data.proxies = ENTRIES;
         data.activeId = activeId;
         data.enabled = enabled;
         data.testTarget = testTarget;
         try (Writer writer = new FileWriter(target)) {
            GSON.toJson(data, writer);
         }
      } catch (Exception ignored) {
      }
   }
}
