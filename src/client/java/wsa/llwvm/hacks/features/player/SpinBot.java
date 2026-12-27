package wsa.llwvm.hacks.features.player;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.util.Mth;

/**
 * CS:GO HvH-style spinbot: constantly spins the server yaw (pitch by mode)
 * through the core RotationManager, so movement correction stays consistent.
 */
public class SpinBot extends Module {

    @Setting
    public static final ListValue mode = new ListValue(
            "Mode",
            new String[]{"Normal", "Jitter", "Down", "Up"},
            "Down"
    );

    @Setting
    private final FloatValue spinSpeed = new FloatValue(
            "Spin Speed",
            30f,
            -180f,
            180f
    );

    @Setting
    private final FloatValue pitch = new FloatValue(
            "Pitch",
            90f,
            -90f,
            90f
    );

    @Setting
    private final BooleanValue randomPitch = new BooleanValue("Random Pitch", false, () -> {
        String m = mode.get().toLowerCase(java.util.Locale.ROOT);
        return m.equals("normal") || m.equals("jitter");
    });

    private float spinYaw;
    private boolean initialized;

    public SpinBot() {
        super("Spin Bot", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onEnable() {
        initialized = false;
    }

    @Override
    public void onDisable() {
        if (mc.player == null || Client.rotationManager == null) return;
        Client.rotationManager.stopRotation();
        initialized = false;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null || Client.rotationManager == null) return;
        if (!initialized) {
            spinYaw = mc.player.getYRot();
            initialized = true;
        }

        float turn = spinSpeed.get();
        float targetPitch;
        switch (mode.get().toLowerCase(java.util.Locale.ROOT)) {
            case "jitter" -> {
                spinYaw = Mth.wrapDegrees(spinYaw + turn * (mc.player.tickCount % 2 == 0 ? 1f : -1f));
                targetPitch = randomPitch.get() ? (float) (Math.random() * 180.0 - 90.0) : pitch.get();
            }
            case "down" -> {
                spinYaw = Mth.wrapDegrees(spinYaw + turn);
                targetPitch = 90f;
            }
            case "up" -> {
                spinYaw = Mth.wrapDegrees(spinYaw + turn);
                targetPitch = -90f;
            }
            default -> {
                spinYaw = Mth.wrapDegrees(spinYaw + turn);
                targetPitch = randomPitch.get() ? (float) (Math.random() * 180.0 - 90.0) : pitch.get();
            }
        }
        Client.rotationManager.startRotation(spinYaw, Math.clamp(targetPitch, -90f, 90f), 180f);
    }
}
