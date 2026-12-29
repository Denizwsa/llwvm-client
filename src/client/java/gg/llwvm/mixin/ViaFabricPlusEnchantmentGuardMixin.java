package gg.llwvm.mixin;

import com.viaversion.viafabricplus.features.v1_20_5.EnchantmentAttributesEmulation1_20_6;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents ViaFabricPlus from crashing when the server does not sync an enchantment registry. */
@Mixin(value = EnchantmentAttributesEmulation1_20_6.class, remap = false)
public class ViaFabricPlusEnchantmentGuardMixin {
    @Inject(method = "getEquipmentLevel", at = @At("HEAD"), cancellable = true, remap = false)
    private static void llwvm$guardMissingEnchantment(ResourceKey<Enchantment> key, LivingEntity entity,
                                                      CallbackInfoReturnable<Integer> cir) {
        if (key == null || entity == null || entity.level() == null
              || entity.level().registryAccess() == null
              || entity.level().registryAccess().get(key).isEmpty()) {
            cir.setReturnValue(0);
        }
    }
}
