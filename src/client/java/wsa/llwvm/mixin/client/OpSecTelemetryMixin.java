package wsa.llwvm.mixin.client;

import com.mojang.authlib.minecraft.TelemetrySession;
import com.mojang.authlib.services.MinecraftServicesUserApiService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.hacks.features.player.OpSec;

import java.util.concurrent.Executor;

@Mixin(value = MinecraftServicesUserApiService.class, remap = false)
public class OpSecTelemetryMixin {
    @Inject(method = "newTelemetrySession", at = @At("HEAD"), cancellable = true)
    private void opsec$disableTelemetry(Executor executor, CallbackInfoReturnable<TelemetrySession> cir) {
        if (OpSec.telemetryDisabled()) cir.setReturnValue(TelemetrySession.DISABLED);
    }
}
