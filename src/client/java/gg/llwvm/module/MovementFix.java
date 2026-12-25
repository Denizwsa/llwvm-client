package gg.llwvm.module;

import gg.llwvm.core.MovementFixUtil;
import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.RotationManager;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import gg.llwvm.mixin.accessor.ClientInputAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

/**
 * Snaps the movement sector to the yaw actually sent to the server when
 * silent rotations are active. Rewrites both moveVector and keyPresses so
 * travel and the single ServerboundPlayerInputPacket always agree.
 */
public final class MovementFix extends Module {
    private final Setting.Mode mode = mode("Mode", "Silent rotation only", "Silent rotation only", "Always");
    private final Setting.Number sneakScale = num("Sneak scale", 0.3, 0.0, 1.0, 0.05);

    public MovementFix() {
        super("MovementFix", Category.MOVEMENT, 0);
        keybind.visible = false;
        setEnabled(true);
    }

    @Override protected void onEnable() {}

    @Override protected void onDisable() {}

    @Subscribe(priority = 50)
    public void onPostApplyInput(Events.PostApplyInputEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.input == null) return;
        boolean hasRotation = RotationManager.hasActive();
        if (mode.get().equals("Silent rotation only") && !hasRotation) return;

        ClientInput input = player.input;
        Vec2 vec = input.getMoveVector();
        if (Math.abs(vec.x) < 1.0E-4F && Math.abs(vec.y) < 1.0E-4F) return;

        float clientYaw = player.getYRot();
        float serverYaw = hasRotation ? RotationManager.activeYaw() : clientYaw;
        float[] snapped = MovementFixUtil.snap(clientYaw, serverYaw, vec.y, vec.x,
                player.isShiftKeyDown(), sneakScale.getFloat());

        // x = strafe (left - right), y = forward (forward - backward)
        ((ClientInputAccessor) input).setMoveVector(new Vec2(snapped[1], snapped[0]));

        // Keep the input packet in agreement with travel (no extra corrective packet).
        Input old = input.keyPresses;
        if (old == null) old = Input.EMPTY;
        float f = snapped[0];
        float s = snapped[1];
        input.keyPresses = new Input(f > 0.0F, f < 0.0F, s > 0.0F, s < 0.0F,
                old.jump(), old.shift(), old.sprint());
    }
}
