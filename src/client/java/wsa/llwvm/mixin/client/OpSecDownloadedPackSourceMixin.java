package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.Pack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.opsec.LangOnlyPackResources;

import java.nio.file.Path;
import java.util.stream.Stream;

@Mixin(DownloadedPackSource.class)
public abstract class OpSecDownloadedPackSourceMixin {
    @WrapOperation(
            method = "loadRequestedPacks",
            at = @At(value = "NEW", target = "(Ljava/nio/file/Path;)Lnet/minecraft/server/packs/FilePackResources$FileResourcesSupplier;"))
    private FilePackResources.FileResourcesSupplier opsec$wrapFilePackSupplier(
            Path file,
            Operation<FilePackResources.FileResourcesSupplier> original,
            @Local PackReloadConfig.IdAndPath idAndPath) {
        FilePackResources.FileResourcesSupplier real = original.call(file);
        if (!OpSec.shouldWrapServerPacks() || idAndPath == null) return real;
        return new FilePackResources.FileResourcesSupplier(file) {
            @Override
            public PackMetadataResources openMetadata(PackLocationInfo loc) {
                return real.openMetadata(loc);
            }

            @Override
            public Stream<PackResources> openResources(PackLocationInfo loc, Pack.Metadata metadata) {
                return real.openResources(loc, metadata).map(res -> new LangOnlyPackResources(res));
            }
        };
    }
}
