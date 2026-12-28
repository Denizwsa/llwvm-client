package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.KnownPacksManager;
import net.minecraft.server.packs.repository.KnownPack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.opsec.OpSecRegistry;

import java.util.ArrayList;
import java.util.List;

@Mixin(KnownPacksManager.class)
public class OpSecKnownPacksManagerMixin {
    @ModifyReturnValue(method = "trySelectingPacks", at = @At("RETURN"))
    private List<KnownPack> opsec$filterKnownPacks(List<KnownPack> original) {
        if (!OpSec.isActive() || original == null) return original;
        List<KnownPack> filtered = new ArrayList<>(original.size());
        for (KnownPack pack : original) {
            if ("minecraft".equals(pack.namespace())) {
                filtered.add(pack);
                continue;
            }
            if (OpSec.spoofAsVanilla()) continue;
            if (OpSecRegistry.isWhitelistedKnownPack(pack)) filtered.add(pack);
        }
        return filtered;
    }
}
