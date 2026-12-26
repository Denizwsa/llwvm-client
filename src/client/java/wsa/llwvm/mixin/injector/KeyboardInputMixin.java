package wsa.llwvm.mixin.injector;

import wsa.llwvm.hacks.features.combat.Velocity;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.MovementFix;
import wsa.llwvm.hacks.features.exploit.LookTP;
import wsa.llwvm.hacks.features.exploit.Teleportation;
import wsa.llwvm.hacks.features.player.Scaffold;
import wsa.llwvm.hacks.features.combat.WTap;
import wsa.llwvm.utils.GuiInputBlocker;
import wsa.llwvm.utils.move.InputUtil;
import wsa.llwvm.utils.navigation.Navigator;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void fixMovementAndStopWhenImguiCapturesKeyboard(CallbackInfo ci) {
        ClientInput input = (ClientInput) (Object) this;
        if (Navigator.applyInput(input)) {
            MovementFix.updateInput(input);
            return;
        }

        LookTP lookTP = Teleportation.lookTeleport();

        if (lookTP != null && lookTP.shouldStopClientInput()) {
            InputUtil.stop(input);
            MovementFix.updateInput(input);
            Scaffold.hookEdgeSafeSneakInput(input);
            return;
        }

        if (!GuiInputBlocker.shouldBlockGameMovement()) {
            MovementFix.updateInput(input);
            Scaffold.hookEdgeSafeSneakInput(input);
            Velocity.hookJumpResetInput(input);
            Scaffold.hookTellyJumpInput(input);
            Scaffold.hookAutoInputFix(input);
            WTap.hookWTapInput(input);
            return;
        }

        GuiInputBlocker.releaseMovementKeys();
        InputUtil.stop(input);
        MovementFix.updateInput(input);
        Scaffold.hookEdgeSafeSneakInput(input);
    }
}
