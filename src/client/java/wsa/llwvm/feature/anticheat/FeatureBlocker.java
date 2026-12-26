package wsa.llwvm.feature.anticheat;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Records blocked features per anti-cheat and notifies listeners once per block transition. */
public final class FeatureBlocker {
   public interface Listener {
      void onBlocked(Feature feature, AntiCheat antiCheat, String reason);
   }

   public enum AntiCheat {
      WATCHDOG,
      GRIM,
      VULCAN,
      NCP,
      SPARKY,
      VERUS,
      INTAVE,
      VANILLA,
      UNKNOWN
   }

   private static final Set<AntiCheat> antiCheats = ConcurrentHashMap.newKeySet();
   private static final Map<Feature, String> blocked = new ConcurrentHashMap<>();
   private static final Set<Listener> listeners = ConcurrentHashMap.newKeySet();
   private static volatile boolean restrictionsEnabled = true;

   private FeatureBlocker() {
   }

   public static boolean isRestrictionsEnabled() {
      return restrictionsEnabled;
   }

   public static void setRestrictionsEnabled(boolean enabled) {
      restrictionsEnabled = enabled;
   }

   public static boolean isAllowed(Feature feature) {
      return feature == null || !restrictionsEnabled || feature.unrestricted || !blocked.containsKey(feature);
   }

   public static boolean isBlocked(Feature feature) {
      return !isAllowed(feature);
   }

   public static void block(Feature feature, AntiCheat antiCheat, String reason) {
      if (feature == null) {
         return;
      }
      String previous = blocked.putIfAbsent(feature, reason == null ? "" : reason);
      if (antiCheat != null) {
         antiCheats.add(antiCheat);
      }
      if (previous == null && !feature.unrestricted) {
         AntiCheat effective = antiCheat == null ? AntiCheat.UNKNOWN : antiCheat;
         for (Listener listener : listeners) {
            listener.onBlocked(feature, effective, reason);
         }
      }
   }

   public static void unblock(Feature feature) {
      if (feature != null) {
         blocked.remove(feature);
      }
   }

   public static void clear() {
      blocked.clear();
      antiCheats.clear();
   }

   public static String blockedReason(Feature feature) {
      return feature == null ? null : blocked.get(feature);
   }

   public static void registerAntiCheat(AntiCheat antiCheat) {
      if (antiCheat != null) {
         antiCheats.add(antiCheat);
      }
   }

   public static void unregisterAntiCheat(AntiCheat antiCheat) {
      antiCheats.remove(antiCheat);
   }

   public static Set<AntiCheat> antiCheats() {
      return Collections.unmodifiableSet(antiCheats);
   }

   public static Map<Feature, String> blocked() {
      return Collections.unmodifiableMap(blocked);
   }

   public static void addListener(Listener listener) {
      if (listener != null) {
         listeners.add(listener);
      }
   }

   public static void removeListener(Listener listener) {
      listeners.remove(listener);
   }
}
