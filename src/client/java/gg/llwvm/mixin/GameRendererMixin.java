package gg.llwvm.mixin;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.event.Events;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "render()V", at = @At("HEAD"))
    private void llwvm$renderWorld(CallbackInfo ci) {
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        LlwvmClient.BUS.post(new Events.RenderWorldEvent(partial));
    }
}
