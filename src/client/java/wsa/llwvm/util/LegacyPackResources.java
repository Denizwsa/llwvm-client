package wsa.llwvm.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.InclusiveRange;

/**
 * PackResources wrapper for pre-1.13 resource packs. Serves old block, item and
 * armour layout/names under modern ids, translates legacy model references,
 * and reports a modern pack format so MC 26.4 loads the pack cleanly.
 */
public final class LegacyPackResources implements PackResources {
   private static final InclusiveRange<PackFormat> MODERN_FORMATS =
         new InclusiveRange<>(PackFormat.of(75), PackFormat.of(75));

   private final PackResources delegate;

   private LegacyPackResources(PackResources delegate) {
      this.delegate = delegate;
   }

   /** Wraps the pack when its pack.mcmeta declares a 1.8-era pack_format. */
   public static PackResources wrapIfLegacy(PackResources pack) {
      try {
         IoSupplier<InputStream> meta = pack.getRootResource("pack.mcmeta");
         if (meta == null)
            return pack;
         try (InputStream in = meta.get()) {
            JsonObject root = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject section = root.has("pack") && root.get("pack").isJsonObject() ? root.getAsJsonObject("pack") : null;
            int format = section != null && section.has("pack_format") ? section.get("pack_format").getAsInt() : 0;
            return LegacyPackPaths.isLegacyPackFormat(format) ? new LegacyPackResources(pack) : pack;
         }
      } catch (Throwable ignored) {
         return pack;
      }
   }

   @Override
   public IoSupplier<InputStream> getRootResource(String... path) {
      return this.delegate.getRootResource(path);
   }

   @Override
   public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
      IoSupplier<InputStream> direct = this.delegate.getResource(type, id);
      if (direct != null)
         return direct;
      if (type != PackType.CLIENT_RESOURCES || !"minecraft".equals(id.getNamespace()))
         return null;

      Identifier legacy = LegacyPackPaths.toLegacy(id);
      if (legacy == null)
         legacy = LegacyPackPaths.toLegacyArmor(id);
      IoSupplier<InputStream> found = legacy == null ? null : this.delegate.getResource(type, legacy);
      if (found != null)
         return found;

      if (id.getPath().startsWith("models/block/") || id.getPath().startsWith("models/item/")) {
         Identifier oldModel = Identifier.fromNamespaceAndPath("minecraft", id.getPath());
         IoSupplier<InputStream> model = this.delegate.getResource(type, oldModel);
         if (model != null)
            return translateModelJson(model);
      }
      return null;
   }

   /** Rewrites 1.8 model texture references and parents into modern ids. */
   private static IoSupplier<InputStream> translateModelJson(IoSupplier<InputStream> original) {
      return () -> {
         try (InputStream in = original.get()) {
            JsonObject root = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("parent") && root.get("parent").isJsonPrimitive()) {
               String parent = LegacyPackPaths.toModernModelTexture(root.get("parent").getAsString());
               if (parent != null)
                  root.addProperty("parent", parent);
            }
            if (root.has("textures") && root.get("textures").isJsonObject()) {
               JsonObject textures = root.getAsJsonObject("textures");
               for (Map.Entry<String, JsonElement> entry : new java.util.ArrayList<>(textures.entrySet())) {
                  if (!entry.getValue().isJsonPrimitive())
                     continue;
                  String modern = LegacyPackPaths.toModernModelTexture(entry.getValue().getAsString());
                  if (modern != null)
                     textures.addProperty(entry.getKey(), modern);
               }
            }
            return new ByteArrayInputStream(root.toString().getBytes(StandardCharsets.UTF_8));
         }
      };
   }

   @Override
   public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
      boolean leggings = path.startsWith("textures/entity/equipment/humanoid_leggings");
      ResourceOutput translating = (id, supplier) -> {
         Identifier modern = type == PackType.CLIENT_RESOURCES ? toModernId(id, leggings) : null;
         IoSupplier<InputStream> out = supplier;
         if (type == PackType.CLIENT_RESOURCES && modern != null
               && (modern.getPath().startsWith("models/block/") || modern.getPath().startsWith("models/item/")))
            out = translateModelJson(supplier);
         if (modern != null || isLegacyPath(id))
            output.accept(modern != null ? modern : id, out);
      };
      this.delegate.listResources(type, namespace, path, translating);
      if (type == PackType.CLIENT_RESOURCES) {
         String legacyDir = legacyDir(path);
         if (legacyDir != null)
            this.delegate.listResources(type, namespace, legacyDir, translating);
      }
   }

   private static boolean isLegacyPath(Identifier id) {
      String p = id.getPath();
      return p.startsWith("textures/blocks/") || p.startsWith("textures/items/")
            || p.startsWith("textures/models/armor/");
   }

   private static Identifier toModernId(Identifier id, boolean leggings) {
      if (!"minecraft".equals(id.getNamespace()))
         return null;
      String path = id.getPath();
      if (path.startsWith("textures/blocks/") || path.startsWith("textures/items/"))
         return LegacyPackPaths.toModern(id);
      if (path.startsWith("textures/models/armor/")) {
         boolean wantsLayer2 = path.endsWith("_layer_2.png");
         if (wantsLayer2 == leggings)
            return LegacyPackPaths.toModernArmor(id);
         return null;
      }
      return null;
   }

   private static String legacyDir(String path) {
      if (path.equals("textures/block") || path.startsWith("textures/block/"))
         return "textures/blocks" + path.substring("textures/block".length());
      if (path.equals("textures/item") || path.startsWith("textures/item/"))
         return "textures/items" + path.substring("textures/item".length());
      if (path.equals("textures/entity/equipment/humanoid") || path.startsWith("textures/entity/equipment/humanoid/"))
         return "textures/models/armor";
      if (path.equals("textures/entity/equipment/humanoid_leggings")
            || path.startsWith("textures/entity/equipment/humanoid_leggings/"))
         return "textures/models/armor";
      return null;
   }

   @Override
   public Set<String> getNamespaces(PackType type) {
      return this.delegate.getNamespaces(type);
   }

   @Override
   public <T> T getMetadataSection(MetadataSectionType<T> type) throws IOException {
      T section = this.delegate.getMetadataSection(type);
      if (section instanceof PackMetadataSection packMeta
            && (type == PackMetadataSection.CLIENT_TYPE || type == PackMetadataSection.FALLBACK_TYPE))
         return cast(new PackMetadataSection(packMeta.description(), MODERN_FORMATS));
      return section;
   }

   @SuppressWarnings("unchecked")
   private static <T> T cast(Object value) {
      return (T) value;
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
