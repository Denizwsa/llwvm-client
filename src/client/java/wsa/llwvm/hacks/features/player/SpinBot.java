package wsa.llwvm.hacks.features.player;



import wsa.llwvm.Client;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.input.Keys;

public class SpinBot extends Module {

    public SpinBot() {
        super("Spin Bot", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private final FloatValue spinSpeed = new FloatValue(
            "Spin Speed",
            30f,
            -40f,
            40f
    );

    @Setting
    private final FloatValue pitch = new FloatValue(
            "Pitch",
            90f,
            -90f,
            90f
    );

    private static float spinYaw = 0f;

    @Override
    public void onDisable() {
        if (mc.player == null) return;

        spinYaw = 0f;
        Client.rotationManager.stopRotation();
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) return;

        if (spinYaw >= 360f || spinYaw <= -360f)
            spinYaw = 0f;

        spinYaw += spinSpeed.get();

        Client.rotationManager.startRotation(spinYaw, pitch.get(), 180f);
    }
}
