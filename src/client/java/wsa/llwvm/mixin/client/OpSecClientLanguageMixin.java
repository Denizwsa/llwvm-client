package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.opsec.OpSecRegistry;

import java.io.InputStream;
import java.util.List;
import java.util.function.BiConsumer;

@Mixin(ClientLanguage.class)
public class OpSecClientLanguageMixin {
    @Inject(method = "loadFrom", at = @At("HEAD"))
    private static void opsec$onLoadStart(
            ResourceManager resourceManager, List<String> filenames, boolean defaultRightToLeft,
            CallbackInfoReturnable<ClientLanguage> cir) {
        OpSecRegistry.beginLanguageReload();
    }

    @Inject(method = "loadFrom", at = @At("RETURN"))
    private static void opsec$onLoadComplete(
            ResourceManager resourceManager, List<String> filenames, boolean defaultRightToLeft,
            CallbackInfoReturnable<ClientLanguage> cir) {
        OpSecRegistry.commitLanguageReload();
    }

    @WrapOperation(
            method = "appendFrom",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/locale/Language;loadFromJson(Ljava/io/InputStream;Ljava/util/function/BiConsumer;)V"))
    private static void opsec$trackTranslationKeys(
            InputStream stream, BiConsumer<String, String> output, Operation<Void> original,
            @Local Resource resource) {
        PackResources pack = resource.source();
        String sourceId = resource.sourcePackId();
        String packId = safePackId(pack);
        String ownerId = sourceId != null ? sourceId : packId;

        String modId = resolveModId(pack, packId);
        if (modId != null) {
            original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                OpSecRegistry.recordTranslationKey(key, modId);
                output.accept(key, value);
            });
            return;
        }

        if (isServerPackId(packId) || isServerPackId(sourceId)) {
            original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                OpSecRegistry.recordServerPackTranslation(key, value);
                output.accept(key, value);
            });
            return;
        }

        if ("vanilla".equals(ownerId) || (pack != null && pack.getClass().getName().contains("Vanilla"))) {
            original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                OpSecRegistry.recordVanillaKey(key);
                output.accept(key, value);
            });
            return;
        }

        original.call(stream, output);
    }

    @Unique
    private static String safePackId(PackResources pack) {
        try {
            return pack == null ? null : pack.packId();
        } catch (Exception ignored) {
            return null;
        }
    }

    @Unique
    private static boolean isServerPackId(String id) {
        return id != null && (id.equals("server") || id.startsWith("server/"));
    }

    @Unique
    private static String resolveModId(PackResources pack, String packId) {
        if (pack != null) {
            try {
                var method = pack.getClass().getMethod("getFabricModMetadata");
                Object metadata = method.invoke(pack);
                if (metadata != null) {
                    var getId = metadata.getClass().getMethod("getId");
                    Object id = getId.invoke(metadata);
                    if (id instanceof String s && !s.isEmpty()) return s;
                }
            } catch (Exception ignored) {
            }
            try {
                var method = pack.getClass().getMethod("getModMetadata");
                Object metadata = method.invoke(pack);
                if (metadata != null) {
                    var getId = metadata.getClass().getMethod("getId");
                    Object id = getId.invoke(metadata);
                    if (id instanceof String s && !s.isEmpty()) return s;
                }
            } catch (Exception ignored) {
            }
        }
        if (packId != null && !packId.isEmpty() && !isServerPackId(packId)) {
            if (FabricLoader.getInstance().getModContainer(packId).isPresent()) return packId;
            String cleaned = packId.replace("fabric/", "").replace("mod/", "");
            if (!cleaned.isEmpty() && FabricLoader.getInstance().getModContainer(cleaned).isPresent()) return cleaned;
        }
        return null;
    }
}
