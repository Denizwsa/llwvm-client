package wsa.llwvm.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.hacks.features.player.OpSec;

@Mixin(Minecraft.class)
public class OpSecMinecraftTelemetryMixin {
    @Inject(method = "allowsTelemetry", at = @At("HEAD"), cancellable = true)
    private void opsec$disableTelemetry(CallbackInfoReturnable<Boolean> cir) {
        if (OpSec.telemetryDisabled()) cir.setReturnValue(false);
    }
}
