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
import java.util.Locale;
import java.util.UUID;

/** Persistent proxy list and routing configuration stored in llwvm/proxies.json. */
public final class LlwvmProxies {
   public static final String DEFAULT_TEST_TARGET = "mc.hypixel.net:25565";
   public static final String DIRECT = "DIRECT";

   /** Maps a host pattern (wildcards allowed) to a proxy id, or DIRECT to bypass all proxies. */
   public static final class Rule {
      public String pattern = "";
      public String proxyId = DIRECT;

      public Rule() {}

      public Rule(String pattern, String proxyId) {
         this.pattern = pattern;
         this.proxyId = proxyId == null || proxyId.isBlank() ? DIRECT : proxyId;
      }

      public Rule copy() {
         return new Rule(pattern, proxyId);
      }
   }

   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final List<ProxyEntry> ENTRIES = new ArrayList<>();
   private static final List<Rule> RULES = new ArrayList<>();
   private static String activeId;
   private static boolean enabled;
   private static boolean autoSelect;
   private static boolean fallback;
   private static String testTarget = DEFAULT_TEST_TARGET;
   private static boolean loaded;
   private static volatile String connectHint;
   private static volatile long connectHintAt;

   private LlwvmProxies() {
   }

   private static final class Data {
      List<ProxyEntry> proxies;
      List<Rule> rules;
      String activeId;
      boolean enabled;
      boolean autoSelect;
      boolean fallback;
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
            if (data.rules != null) {
               for (Rule rule : data.rules) {
                  if (rule == null || rule.pattern == null || rule.pattern.isBlank())
                     continue;
                  rule.pattern = normalizePattern(rule.pattern);
                  rule.proxyId = rule.proxyId == null || rule.proxyId.isBlank() ? DIRECT : rule.proxyId;
                  RULES.add(rule);
               }
            }
            activeId = data.activeId;
            enabled = data.enabled;
            autoSelect = data.autoSelect;
            fallback = data.fallback;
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

   public static synchronized ProxyEntry find(String id) {
      ensureLoaded();
      if (id == null)
         return null;
      for (ProxyEntry entry : ENTRIES)
         if (entry.id.equals(id))
            return entry.copy();
      return null;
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

   public static synchronized int addAll(List<ProxyEntry> entries) {
      ensureLoaded();
      int added = 0;
      if (entries == null)
         return 0;
      for (ProxyEntry entry : entries) {
         if (entry == null || !entry.isValid())
            continue;
         boolean duplicate = ENTRIES.stream().anyMatch(e -> e.type.equalsIgnoreCase(entry.type)
               && e.host.equalsIgnoreCase(entry.host) && e.port == entry.port
               && eq(e.username, entry.username) && eq(e.password, entry.password));
         if (duplicate)
            continue;
         ENTRIES.add(entry.copy());
         added++;
      }
      if (added > 0)
         save();
      return added;
   }

   private static boolean eq(String a, String b) {
      return (a == null ? "" : a).equals(b == null ? "" : b);
   }

   /** Applies auto-detected protocol types to existing entries and saves once. */
   public static synchronized int applyTypes(java.util.Map<String, String> types) {
      ensureLoaded();
      if (types == null || types.isEmpty())
         return 0;
      int changed = 0;
      for (ProxyEntry entry : ENTRIES) {
         String detected = types.get(entry.id);
         if (detected == null)
            continue;
         String normalized = ProxyEntry.normalizeType(detected);
         if (entry.type.equalsIgnoreCase(normalized))
            continue;
         entry.type = normalized;
         ProxyChecker.clear(entry.id);
         changed++;
      }
      if (changed > 0)
         save();
      return changed;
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

   // ------------------------------------------------------------------ routing rules

   public static synchronized List<Rule> rules() {
      ensureLoaded();
      List<Rule> out = new ArrayList<>(RULES.size());
      for (Rule rule : RULES)
         out.add(rule.copy());
      return out;
   }

   public static synchronized void addRule(String pattern, String proxyId) {
      ensureLoaded();
      String p = normalizePattern(pattern);
      if (p.isEmpty())
         return;
      String id = proxyId == null || proxyId.isBlank() ? DIRECT : proxyId;
      RULES.removeIf(r -> r.pattern.equalsIgnoreCase(p));
      RULES.add(0, new Rule(p, id));
      save();
   }

   public static synchronized void removeRule(String pattern) {
      ensureLoaded();
      String p = normalizePattern(pattern);
      RULES.removeIf(r -> r.pattern.equalsIgnoreCase(p));
      save();
   }

   public static synchronized void clearRules() {
      ensureLoaded();
      RULES.clear();
      save();
   }

   public static synchronized boolean isAutoSelect() {
      ensureLoaded();
      return autoSelect;
   }

   public static synchronized void setAutoSelect(boolean on) {
      ensureLoaded();
      autoSelect = on;
      save();
   }

   public static synchronized boolean isFallback() {
      ensureLoaded();
      return fallback;
   }

   public static synchronized void setFallback(boolean on) {
      ensureLoaded();
      fallback = on;
      save();
   }

   public static String normalizePattern(String raw) {
      String p = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
      if (p.startsWith("*."))
         return p;
      int scheme = p.indexOf("://");
      if (scheme >= 0)
         p = p.substring(scheme + 3);
      int slash = p.indexOf('/');
      if (slash >= 0)
         p = p.substring(0, slash);
      if (p.startsWith("[")) {
         int end = p.indexOf(']');
         if (end > 0)
            return p.substring(1, end);
      }
      int colon = p.lastIndexOf(':');
      if (colon > 0 && p.indexOf(':') == colon)
         p = p.substring(0, colon);
      return p;
   }

   public static boolean matchesPattern(String pattern, String host) {
      String p = normalizePattern(pattern);
      String h = normalizePattern(host);
      if (p.isEmpty() || h.isEmpty())
         return false;
      if (p.equals("*") || p.equals("all"))
         return true;
      if (p.equals(h))
         return true;
      if (p.startsWith("*.")) {
         String suffix = p.substring(1);
         return h.endsWith(suffix) || h.equals(p.substring(2));
      }
      if (p.contains("*")) {
         String regex = "\\Q" + p.replace("*", "\\E.*\\Q") + "\\E";
         return h.matches(regex);
      }
      return false;
   }

   /**
    * Resolves the proxy for one connection: host rule (DIRECT or proxy) >
    * per-account binding > auto-select lowest latency > global active proxy.
    */
   public static synchronized ProxyEntry resolve(String host, String accountProxyId) {
      ensureLoaded();
      if (!enabled)
         return null;
      String h = host == null ? "" : host;
      for (Rule rule : RULES) {
         if (!matchesPattern(rule.pattern, h))
            continue;
         if (DIRECT.equalsIgnoreCase(rule.proxyId))
            return null;
         ProxyEntry pinned = find(rule.proxyId);
         if (pinned != null)
            return pinned;
         break;
      }
      if (accountProxyId != null && !accountProxyId.isBlank()) {
         ProxyEntry bound = find(accountProxyId);
         if (bound != null)
            return bound;
      }
      if (autoSelect) {
         ProxyEntry best = bestByLatency();
         if (best != null)
            return best;
      }
      return active();
   }

   /** Proxies to try in order when fallback is enabled. Direct is not included here. */
   public static synchronized List<ProxyEntry> candidates(ProxyEntry primary) {
      ensureLoaded();
      List<ProxyEntry> out = new ArrayList<>();
      if (primary != null)
         out.add(primary.copy());
      if (fallback) {
         List<ProxyEntry> sorted = new ArrayList<>();
         for (ProxyEntry entry : ENTRIES) {
            if (primary != null && entry.id.equals(primary.id))
               continue;
            ProxyChecker.Result res = ProxyChecker.result(entry.id);
            if (res.state == ProxyChecker.State.OK)
               sorted.add(entry.copy());
         }
         sorted.sort((a, b) -> Long.compare(ProxyChecker.result(a.id).latencyMs, ProxyChecker.result(b.id).latencyMs));
         out.addAll(sorted);
      }
      return out;
   }

   public static synchronized ProxyEntry bestByLatency() {
      ensureLoaded();
      ProxyEntry best = null;
      long bestLatency = Long.MAX_VALUE;
      for (ProxyEntry entry : ENTRIES) {
         ProxyChecker.Result res = ProxyChecker.result(entry.id);
         if (res.state != ProxyChecker.State.OK)
            continue;
         if (res.latencyMs < bestLatency) {
            bestLatency = res.latencyMs;
            best = entry.copy();
         }
      }
      return best;
   }

   /** Raw host captured from ConnectScreen so routing rules match hostnames, not resolved IPs. */
   public static void setConnectHint(String host) {
      if (host == null || host.isBlank())
         return;
      connectHint = host.trim();
      connectHintAt = System.currentTimeMillis();
   }

   public static String connectHint() {
      if (System.currentTimeMillis() - connectHintAt > 60_000L)
         return null;
      return connectHint;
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
         data.rules = RULES;
         data.activeId = activeId;
         data.enabled = enabled;
         data.autoSelect = autoSelect;
         data.fallback = fallback;
         data.testTarget = testTarget;
         try (Writer writer = new FileWriter(target)) {
            GSON.toJson(data, writer);
         }
      } catch (Exception ignored) {
      }
   }
}
