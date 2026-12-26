package wsa.llwvm.feature.hud;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import wsa.llwvm.Client;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.util.HashMap;
import java.util.Map;

/** Dragged positions of the ClickGUI columns, persisted per client. */
public final class ClickGuiColumns {
   private static final Gson GSON = new Gson();
   private static final Map<String, float[]> OFFSETS = new HashMap<>();
   private static boolean loaded;

   private ClickGuiColumns() {
   }

   private static File file() {
      return new File(Client.configLocation, "clickgui-columns.json");
   }

   private static void ensure() {
      if (loaded) {
         return;
      }
      loaded = true;
      File file = file();
      if (!file.isFile()) {
         return;
      }
      try (Reader reader = new FileReader(file)) {
         Map<String, float[]> saved = GSON.fromJson(reader, new TypeToken<Map<String, float[]>>() {
         }.getType());
         if (saved != null) {
            OFFSETS.putAll(saved);
         }
      } catch (Exception ignored) {
      }
   }

   public static float[] get(String key) {
      ensure();
      float[] offset = OFFSETS.get(key);
      return offset == null ? new float[]{0.0F, 0.0F} : offset.clone();
   }

   public static void set(String key, float x, float y) {
      ensure();
      OFFSETS.put(key, new float[]{x, y});
   }

   public static void save() {
      try {
         File file = file();
         File parent = file.getParentFile();
         if (parent != null) {
            parent.mkdirs();
         }
         try (Writer writer = new FileWriter(file)) {
            GSON.toJson(OFFSETS, writer);
         }
      } catch (Exception ignored) {
      }
   }
}
