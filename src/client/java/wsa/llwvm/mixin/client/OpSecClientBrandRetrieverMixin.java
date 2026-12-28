package wsa.llwvm.mixin.client;

import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.hacks.features.player.OpSec;

@Mixin(ClientBrandRetriever.class)
public class OpSecClientBrandRetrieverMixin {
    @Inject(method = "getClientModName", at = @At("HEAD"), cancellable = true, remap = false)
    private static void opsec$spoofBrand(CallbackInfoReturnable<String> cir) {
        if (OpSec.shouldSpoofBrand()) cir.setReturnValue(OpSec.effectiveBrand());
    }
}
