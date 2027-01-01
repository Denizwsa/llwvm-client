package wsa.llwvm.feature.hud;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import wsa.llwvm.Client;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.nvgu.NVGU;

/**
 * Persisted HUD element placements (position + uniform scale) edited from the
 * HUD Editor screen. Bounds are stored in NanoVG scaled screen coordinates.
 */
public final class HudLayout {

   public static final String ARRAYLIST = "arraylist";
   public static final String SCOREBOARD = "scoreboard";
   public static final String MINIMAP = "minimap";
   public static final String WATERMARK = "watermark";
   public static final String TARGET_HUD = "targetHud";
   public static final String INFO = "info";
   public static final String DYNAMIC_ISLAND = "dynamicIsland";
   public static final String SPOTIFY = "spotify";

   public static final String[] IDS = {ARRAYLIST, SCOREBOARD, MINIMAP, WATERMARK, TARGET_HUD, INFO, DYNAMIC_ISLAND, SPOTIFY};
   public static final String[] LABELS = {"ARRAYLIST", "SCOREBOARD", "RADAR", "WATERMARK", "TARGET HUD", "INFO", "ISLAND", "SPOTIFY"};

   private static final Gson GSON = new Gson();
   private static final Map<String, Placement> PLACEMENTS = new LinkedHashMap<>();
   private static final Map<String, float[]> NATURAL = new LinkedHashMap<>();
   private static boolean loaded;

   private HudLayout() {
   }

   public static final class Placement {
      public float x;
      public float y;
      public float scale = 1f;

      public Placement() {
      }

      public Placement(float x, float y, float scale) {
         this.x = x;
         this.y = y;
         this.scale = Math.max(0.4f, Math.min(2.5f, scale));
      }
   }

   private static File file() {
      return new File(Client.configLocation, "hud-layout.json");
   }

   private static void ensure() {
      if (loaded)
         return;
      loaded = true;
      File file = file();
      if (!file.isFile())
         return;
      try (Reader reader = new FileReader(file)) {
         Map<String, Placement> saved = GSON.fromJson(reader, new TypeToken<Map<String, Placement>>() {
         }.getType());
         if (saved != null)
            PLACEMENTS.putAll(saved);
      } catch (Exception ignored) {
      }
   }

   public static Placement get(String id) {
      ensure();
      return PLACEMENTS.get(id);
   }

   public static void set(String id, float x, float y, float scale) {
      ensure();
      PLACEMENTS.put(id, new Placement(x, y, scale));
   }

   public static void reset(String id) {
      ensure();
      PLACEMENTS.remove(id);
      save();
   }

   public static void resetAll() {
      ensure();
      PLACEMENTS.clear();
      save();
   }

   public static void save() {
      try {
         File file = file();
         File parent = file.getParentFile();
         if (parent != null)
            parent.mkdirs();
         try (Writer writer = new FileWriter(file)) {
            GSON.toJson(PLACEMENTS, writer);
         }
      } catch (Exception ignored) {
      }
   }

   /** Records the natural (untransformed) bounds of an element for the editor. */
   public static void recordNatural(String id, float x, float y, float width, float height) {
      if (width <= 0f || height <= 0f)
         return;
      float[] box = NATURAL.computeIfAbsent(id, k -> new float[4]);
      box[0] = x;
      box[1] = y;
      box[2] = width;
      box[3] = height;
   }

   /** Effective on-screen bounds, including any user placement. */
   public static float[] bounds(String id) {
      float[] natural = NATURAL.get(id);
      if (natural == null)
         return null;
      Placement p = get(id);
      if (p == null)
         return natural.clone();
      return new float[]{p.x, p.y, natural[2] * p.scale, natural[3] * p.scale};
   }

   /** Starts a transform mapping natural bounds to the saved placement; pair with {@link #end(NVGU)}. */
   public static void begin(NVGU vg, String id, float naturalX, float naturalY,
         float naturalWidth, float naturalHeight) {
      recordNatural(id, naturalX, naturalY, naturalWidth, naturalHeight);
      Placement p = get(id);
      vg.save();
      if (p != null) {
         vg.translate(p.x - naturalX * p.scale, p.y - naturalY * p.scale);
         vg.scale(0f, 0f, p.scale);
      }
   }

   public static void end(NVGU vg) {
      vg.restore();
   }
}
