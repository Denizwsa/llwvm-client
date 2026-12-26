package wsa.llwvm.mixin.injector;

import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.render.NoRender;
import wsa.llwvm.hacks.features.render.FullBright;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
public abstract class CommonUniformsMixin {

    @Inject(method = "getNightVision()F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void krs$fullBrightNightVision(CallbackInfoReturnable<Float> cir) {
        if (FullBright.isBrightening())
            cir.setReturnValue(1.0f);
    }

    @Inject(method = "getDarknessFactor()F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void krs$fullBrightDarkness(CallbackInfoReturnable<Float> cir) {
        if (FullBright.isBrightening() || NoRender.active(NoRender.effects))
            cir.setReturnValue(0.0f);
    }
}
