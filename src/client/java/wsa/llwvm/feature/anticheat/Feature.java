package wsa.llwvm.feature.anticheat;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A server-adaptive feature gate. Constants are shared; custom features can be registered. */
public class Feature {
   private static final Map<String, Feature> REGISTRY = Collections.synchronizedMap(new LinkedHashMap<>());

   public static final Feature HITBOXES = register("HITBOXES", false);
   public static final Feature REACH = register("REACH", false);
   public static final Feature FLIGHT = register("FLIGHT", false);
   public static final Feature REGEN = register("REGEN", false);
   public static final Feature GAME_SPEED = register("GAME_SPEED", false);
   public static final Feature NO_MOVEMENT_FIX = register("NO_MOVEMENT_FIX", false);
   public static final Feature HEADLESS = register("HEADLESS", false);
   public static final Feature ANTI_AIM = register("ANTI_AIM", false);
   public static final Feature KILLAURA = register("KILLAURA", false);
   public static final Feature MORE_KNOCKBACK = register("MORE_KNOCKBACK", false);
   public static final Feature KILLAURA_ROTATE = register("KILLAURA_ROTATE", false);
   public static final Feature MOVEMENT_FIX = register("MOVEMENT_FIX", false);
   public static final Feature MOVEMENT_FIX_ADVANCED = register("MOVEMENT_FIX_ADVANCED", false);
   public static final Feature VELOCITY_VERTICAL = register("VELOCITY_VERTICAL", false);
   public static final Feature VELOCITY_HORIZONTAL = register("VELOCITY_HORIZONTAL", false);
   public static final Feature VELOCITY_ZERO = register("VELOCITY_ZERO", false);
   public static final Feature VELOCITY_JUMP_RESET = register("VELOCITY_JUMP_RESET", false);
   public static final Feature CRITICALS_PACKET = register("CRITICALS_PACKET", false);
   public static final Feature CRITICALS_REWOUND = register("CRITICALS_REWOUND", false);
   public static final Feature ANTI_VOID_BLINK = register("ANTI_VOID_BLINK", false);
   public static final Feature ANTI_VOID_PACKET = register("ANTI_VOID_PACKET", false);
   public static final Feature ANTI_VOID_BOUNCE = register("ANTI_VOID_BOUNCE", false);
   public static final Feature SCAFFOLD_NO_ASCEND = register("SCAFFOLD_NO_ASCEND", false);
   public static final Feature SCAFFOLD_TOWER = register("SCAFFOLD_TOWER", false);
   public static final Feature SCAFFOLD_SAME_Y = register("SCAFFOLD_SAME_Y", false);
   public static final Feature SCAFFOLD_MOVEMENT_FIX = register("SCAFFOLD_MOVEMENT_FIX", false);
   public static final Feature SPRINT_STRAFE = register("SPRINT_STRAFE", false);
   public static final Feature DOUBLE_JUMP_MMC = register("DOUBLE_JUMP_MMC", false);
   public static final Feature DOUBLE_JUMP_VANILLA = register("DOUBLE_JUMP_VANILLA", false);
   public static final Feature STEP_VANILLA = register("STEP_VANILLA", false);
   public static final Feature STEP_NCP = register("STEP_NCP", false);
   public static final Feature STEP_MOTION = register("STEP_MOTION", false);
   public static final Feature NO_FALL_PACKET = register("NO_FALL_PACKET", false);
   public static final Feature NO_FALL_SPOOF = register("NO_FALL_SPOOF", false);
   public static final Feature NO_FALL_REWOUND = register("NO_FALL_REWOUND", false);
   public static final Feature TERRAIN_VANILLA = register("TERRAIN_VANILLA", false);
   public static final Feature TERRAIN_VULCAN = register("TERRAIN_VULCAN", false);
   public static final Feature NO_SLOW_SWAP = register("NO_SLOW_SWAP", false);
   public static final Feature NO_SLOW_LEGIT = register("NO_SLOW_LEGIT", true);
   public static final Feature NO_SLOW_NCP = register("NO_SLOW_NCP", false);
   public static final Feature NO_SLOW_CUSTOM = register("NO_SLOW_CUSTOM", true);
   public static final Feature NO_SLOW_REWOUND = register("NO_SLOW_REWOUND", false);
   public static final Feature SPEED_VANILLA = register("SPEED_VANILLA", false);
   public static final Feature SPEED_NCP = register("SPEED_NCP", false);
   public static final Feature SPEED_Y_PORT = register("SPEED_Y_PORT", false);
   public static final Feature PHASE_VERTICAL = register("PHASE_VERTICAL", false);
   public static final Feature PHASE_PACKETLESS = register("PHASE_PACKETLESS", false);
   public static final Feature FLIGHT_REWOUND = register("FLIGHT_REWOUND", false);
   public static final Feature DISABLER_OLD_VULCAN = register("DISABLER_OLD_VULCAN", false);
   public static final Feature SPEED = register("SPEED", false);
   public static final Feature SPRINT = register("SPRINT", false);
   public static final Feature OMNI_SPRINT = register("OMNI_SPRINT", false);
   public static final Feature KEEP_SPRINT = register("KEEP_SPRINT", false);
   public static final Feature DISABLER = register("DISABLER", false);
   public static final Feature BLINK = register("BLINK", false);
   public static final Feature PACKET_CANCEL = register("PACKET_CANCEL", false);
   public static final Feature TRANSACTION_CANCEL = register("TRANSACTION_CANCEL", false);
   public static final Feature KEEP_ALIVE_CANCEL = register("KEEP_ALIVE_CANCEL", false);
   public static final Feature NO_SLOW = register("NO_SLOW", false);
   public static final Feature NO_FALL = register("NO_FALL", false);

   public final String name;
   public final boolean unrestricted;

   public Feature(String name, boolean unrestricted) {
      this.name = name;
      this.unrestricted = unrestricted;
   }

   public boolean isAllowed() {
      return FeatureBlocker.isAllowed(this);
   }

   public static Feature register(String name, boolean unrestricted) {
      Feature feature = new Feature(name, unrestricted);
      REGISTRY.put(name, feature);
      return feature;
   }

   public static Feature forName(String name) {
      synchronized (REGISTRY) {
         return REGISTRY.get(name);
      }
   }

   public static Map<String, Feature> registry() {
      synchronized (REGISTRY) {
         return Collections.unmodifiableMap(new LinkedHashMap<>(REGISTRY));
      }
   }

   @Override
   public String toString() {
      return this.name;
   }
}
