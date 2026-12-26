package gg.llwvm.mixin;

import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import wsa.llwvm.utils.render.GraphicsApiCompatibility;
import wsa.llwvm.utils.render.vulkan.VulkanUiPasses;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FrontendCommandEncoder.class)
public abstract class FrontendCommandEncoderMixin {
    @Inject(method = {
            "submit", "clearColorTexture", "clearColorAndDepthTextures", "clearDepthTexture",
            "clearStencilTexture", "copyTextureToTexture", "writeTimestamp"
    }, at = @At("HEAD"))
    private void llwvm$closeUiPassBeforeCommand(CallbackInfo ci) {
        VulkanUiPasses.closePending();
    }

    @Inject(method = "submit", at = @At("HEAD"))
    private void llwvm$completeCompatibilityReadbacks(CallbackInfo ci) {
        GraphicsApiCompatibility.completeDeferredReadbacks();
    }
}
