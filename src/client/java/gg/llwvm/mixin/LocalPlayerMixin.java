package gg.llwvm.mixin;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.event.Events;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
    @Inject(method = "aiStep()V", at = @At("HEAD"))
    private void llwvm$preUpdate(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PlayerPreUpdateEvent());
    }

    @Inject(method = "aiStep()V", at = @At("TAIL"))
    private void llwvm$postUpdate(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PlayerPostUpdateEvent());
    }

    @Inject(method = "applyInput()V", at = @At("TAIL"))
    private void llwvm$postApplyInput(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PostApplyInputEvent());
    }

    @Inject(method = "sendChanges()V", at = @At("HEAD"))
    private void llwvm$preSendChanges(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PreSendChangesEvent());
    }
}
