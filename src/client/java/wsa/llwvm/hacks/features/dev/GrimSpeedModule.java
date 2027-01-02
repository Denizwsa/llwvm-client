package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.GrimResyncEngine;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.hacks.features.movement.speed.features.GrimResyncSpeed;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;

public class GrimSpeedModule extends Module {

    public GrimSpeedModule() {
        super("Grim Speed", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private static final ListValue mode = new ListValue(
            "Mode",
            new String[]{"Grim", "Grim Resync"},
            "Grim Resync"
    );

    @Setting
    public static final FloatValue grimResyncSpeed = new FloatValue(
            "Grim Resync Speed", 20f, 4f, 80f,
            () -> mode.get().equalsIgnoreCase("grim resync"));

    @Setting
    public static final BooleanValue grimResyncHover = new BooleanValue(
            "Grim Resync Hover", false,
            () -> mode.get().equalsIgnoreCase("grim resync"));

    @Setting
    public static final BooleanValue grimResyncAutoJump = new BooleanValue(
            "Grim Resync Auto Jump", true,
            () -> mode.get().equalsIgnoreCase("grim resync"));

    private SpeedEvent currentMode;
    private String activeMode;

    @Override
    public String description() {
        return "Standalone GrimAC speed bypasses";
    }

    @Override
    public String tag() {
        return mode.get();
    }

    @Override
    public void onEnable() {
        SpeedModule speedModule = ModuleManager.getModule(SpeedModule.class);
        if (speedModule != null && speedModule.tempEnabled)
            speedModule.setState(false);
        syncMode();
    }

    @Override
    public void onDisable() {
        deactivateCurrent();
    }

    private void syncMode() {
        String selected = mode.get();
        if (currentMode != null && selected.equalsIgnoreCase(activeMode))
            return;
        deactivateCurrent();
        activeMode = selected;
        if (selected.equalsIgnoreCase("Grim")) {
            currentMode = new wsa.llwvm.hacks.features.movement.speed.features.GrimSpeed();
        } else if (selected.equalsIgnoreCase("Grim Resync")) {
            GrimResyncSpeed resync = new GrimResyncSpeed();
            currentMode = resync;
            resync.activate();
        }
    }

    private void deactivateCurrent() {
        GrimResyncEngine.clearConfig(GrimResyncEngine.Source.SPEED);
        currentMode = null;
        activeMode = null;
    }

    private static boolean movementOverridden() {
        return ModuleManager.getModuleState(FlyModule.class) || ModuleManager.getModuleState(GrimFly.class);
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (!movementOverridden() && currentMode != null)
            currentMode.onUpdate(event);
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (!movementOverridden() && currentMode != null)
            currentMode.onMotion(event);
    }

    @Override
    public void onMove(MoveEvent event) {
        if (!movementOverridden() && currentMode != null)
            currentMode.onMove(event);
    }

    @Override
    public void onTick(TickEvent event) {
        if (movementOverridden()) {
            GrimResyncEngine.clearConfig(GrimResyncEngine.Source.SPEED);
            return;
        }
        syncMode();
        if (currentMode != null)
            currentMode.onTick(event);
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
        if (!movementOverridden() && currentMode != null)
            currentMode.onSendPacket(event);
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (!movementOverridden() && currentMode != null)
            currentMode.onReceivedPacket(event);
    }
}
