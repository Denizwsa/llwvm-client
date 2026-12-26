package wsa.llwvm.mixin.injector;

import wsa.llwvm.hacks.features.dev.DevFeatures;
import wsa.llwvm.hacks.features.render.LegacyRenderer;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Biome.class)
public abstract class BiomeMixin {

    @ModifyReturnValue(method = "getWaterColor", at = @At("RETURN"))
    private int legacyRendererWaterColorHook(int original) {
        return LegacyRenderer.waterColor((Biome) (Object) this, original);
    }

    @ModifyReturnValue(method = "getPrecipitationAt", at = @At("RETURN"))
    private Biome.Precipitation krs$devFeaturesPrecipitationHook(Biome.Precipitation original) {
        return DevFeatures.modifyPrecipitation(original);
    }

    @ModifyReturnValue(method = "hasPrecipitation", at = @At("RETURN"))
    private boolean krs$devFeaturesHasPrecipitationHook(boolean original) {
        return DevFeatures.modifyHasPrecipitation(original);
    }
}
