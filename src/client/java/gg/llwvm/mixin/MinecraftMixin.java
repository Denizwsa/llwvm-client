package gg.llwvm.mixin;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.event.Events;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "tick()V", at = @At("HEAD"))
    private void llwvm$preTick(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PreTickEvent());
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void llwvm$postTick(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PostTickEvent());
    }
}
