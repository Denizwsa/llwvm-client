package wsa.llwvm.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * Compatibility layer for 1.8-era and older-format resource packs on MC 26.4:
 * - wraps legacy packs via {@link LegacyPackResources};
 * - normalises invalid resource paths (spaces, uppercase, "- Copy"/"Backup");
 * - cleans atlas JSON sources that collide with vanilla atlases or reference
 *   unavailable trim palettes, which otherwise breaks item/armor rendering.
 */
public final class PackCompatLayer implements PackResources {

   private final PackResources delegate;

   private PackCompatLayer(PackResources delegate) {
      this.delegate = delegate;
   }

   public static PackResources wrap(PackResources pack) {
      return new PackCompatLayer(LegacyPackResources.wrapIfLegacy(pack));
   }

   private static String sanitize(String path) {
      if (validPath(path))
         return path;
      String[] parts = path.split("/", -1);
      StringBuilder out = new StringBuilder();
      for (int i = 0; i < parts.length; i++) {
         if (i > 0)
            out.append('/');
         String part = parts[i].toLowerCase(Locale.ROOT)
               .replace(' ', '_')
               .replace(" - copy", "")
               .replace("_copy", "")
               .replace("_backup", "")
               .replaceAll("_+", "_");
         out.append(part);
      }
      return out.toString();
   }

   private static boolean validPath(String path) {
      for (int i = 0; i < path.length(); i++) {
         char c = path.charAt(i);
         boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
               || c == '/' || c == '.' || c == '_' || c == '-';
         if (!ok)
            return false;
      }
      return true;
   }

   @Override
   public IoSupplier<InputStream> getRootResource(String... path) {
      return this.delegate.getRootResource(path);
   }

   @Override
   public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
      IoSupplier<InputStream> direct = this.delegate.getResource(type, id);
      if (direct != null) {
         if (type == PackType.CLIENT_RESOURCES && "minecraft".equals(id.getNamespace())
               && (id.getPath().equals("atlases/items.json") || id.getPath().equals("atlases/blocks.json")))
            return cleanAtlas(direct);
         return direct;
      }

      String cleaned = sanitize(id.getPath());
      if (!cleaned.equals(id.getPath()) && validPath(cleaned)) {
         Identifier normalised = Identifier.fromNamespaceAndPath(id.getNamespace(), cleaned);
         IoSupplier<InputStream> found = this.delegate.getResource(type, normalised);
         if (found != null)
            return found;
      }

      return null;
   }

   /** Removes atlas sources that duplicate vanilla atlases or need a missing palette. */
   private static IoSupplier<InputStream> cleanAtlas(IoSupplier<InputStream> original) {
      return () -> {
         try (InputStream in = original.get()) {
            JsonObject root = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("sources") && root.get("sources").isJsonArray()) {
               JsonArray sources = root.getAsJsonArray("sources");
               List<JsonElement> keep = new ArrayList<>();
               for (JsonElement element : sources) {
                  if (!element.isJsonObject())
                     continue;
                  JsonObject obj = element.getAsJsonObject();
                  String type = obj.has("type") && obj.get("type").isJsonPrimitive()
                        ? obj.get("type").getAsString() : "";
                  if (type.isEmpty() || type.equals("single")) {
                     String resource = obj.has("resource") && obj.get("resource").isJsonPrimitive()
                           ? obj.get("resource").getAsString() : "";
                     if (resource.startsWith("entity/banner") || resource.startsWith("entity/chest")
                           || resource.startsWith("entity/shulker") || resource.startsWith("entity/conduit")
                           || resource.startsWith("entity/shield_base"))
                        continue;
                  }
                  if (type.equals("paletted_permutations") && obj.has("palette_key")
                        && obj.get("palette_key").getAsString().contains("trim_palette"))
                     continue;
                  keep.add(element);
               }
               JsonArray filtered = new JsonArray();
               for (JsonElement element : keep)
                  filtered.add(element);
               root.add("sources", filtered);
            }
            return new ByteArrayInputStream(root.toString().getBytes(StandardCharsets.UTF_8));
         }
      };
   }

   @Override
   public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
      ResourceOutput sanitizing = (id, supplier) -> {
         String cleaned = sanitize(id.getPath());
         if (!validPath(cleaned))
            return;
         Identifier outId = cleaned.equals(id.getPath()) ? id
               : Identifier.fromNamespaceAndPath(id.getNamespace(), cleaned);
         if (type == PackType.CLIENT_RESOURCES
               && (outId.getPath().equals("atlases/items.json") || outId.getPath().equals("atlases/blocks.json")))
            output.accept(outId, cleanAtlas(supplier));
         else
            output.accept(outId, supplier);
      };
      this.delegate.listResources(type, namespace, path, sanitizing);
      String cleanedPath = sanitize(path);
      if (!cleanedPath.equals(path) && validPath(cleanedPath))
         this.delegate.listResources(type, namespace, cleanedPath, sanitizing);
   }

   @Override
   public Set<String> getNamespaces(PackType type) {
      return this.delegate.getNamespaces(type);
   }

   @Override
   public <T> T getMetadataSection(MetadataSectionType<T> type) throws IOException {
      return this.delegate.getMetadataSection(type);
   }

   @Override
   public PackLocationInfo location() {
      return this.delegate.location();
   }

   @Override
   public void close() {
      this.delegate.close();
   }
}
