package wsa.llwvm.mixin.injector;

import wsa.llwvm.utils.IMinecraft;
import wsa.llwvm.hacks.features.render.Capes;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin implements IMinecraft {

    @Shadow
    @Final
    private GameProfile profile;

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void getSkinTextures(CallbackInfoReturnable<PlayerSkin> ci) {
        if (mc.player == null || !profile.id().equals(mc.player.getGameProfile().id()))
            return;

        ci.setReturnValue(Capes.applyCustomCape(ci.getReturnValue()));
    }
}
