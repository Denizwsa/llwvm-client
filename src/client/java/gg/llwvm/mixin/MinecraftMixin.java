package gg.llwvm.mixin;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.event.Events;
import gg.llwvm.utils.render.GraphicsApiCompatibility;
import net.minecraft.client.Minecraft;
import org.nvgu.NVGU;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;initRenderer(Lcom/mojang/renderpearl/api/device/GpuDevice;)V",
            shift = At.Shift.AFTER))
    private void llwvm$initNanoVG(CallbackInfo ci) {
        GraphicsApiCompatibility.initialize();
        GraphicsApiCompatibility.runWithOpenGlContext(NVGU.INSTANCE::create);
    }

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void llwvm$preTick(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PreTickEvent());
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void llwvm$postTick(CallbackInfo ci) {
        LlwvmClient.BUS.post(new Events.PostTickEvent());
    }
}
