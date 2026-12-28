package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.server.DownloadQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;

import java.nio.file.Path;
import java.util.UUID;

@Mixin(DownloadQueue.class)
public abstract class OpSecDownloadQueueMixin {
    @Shadow @Final private Path cacheDir;

    @SuppressWarnings("UnresolvedMixinReference")
    @ModifyExpressionValue(
            method = {"lambda$runDownload$0", "method_55485"},
            at = @At(value = "INVOKE", target = "Ljava/nio/file/Path;resolve(Ljava/lang/String;)Ljava/nio/file/Path;"),
            require = 0)
    private Path opsec$isolatePackPath(Path original, @Local(argsOnly = true) UUID packId) {
        if (!OpSec.isolatePackCache()) return original;
        if (original == null || original.getParent() == null || !original.getParent().equals(cacheDir)) return original;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getUser() == null) return original;
        UUID accountId = mc.getUser().getProfileId();
        if (accountId == null || packId == null) return original;
        return cacheDir.resolve(accountId.toString()).resolve(packId.toString());
    }
}
