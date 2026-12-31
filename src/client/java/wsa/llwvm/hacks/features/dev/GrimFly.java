package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.GrimResyncEngine;
import wsa.llwvm.hacks.features.movement.fly.FlyEvent;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.hacks.features.movement.fly.features.Grim19To1181Fly;
import wsa.llwvm.hacks.features.movement.fly.features.GrimResyncFly;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;

public class GrimFly extends Module {

    public GrimFly() {
        super("Grim Fly", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private static final ListValue mode = new ListValue(
            "Mode",
            new String[]{"Grim 1.9-1.18.1", "Grim Resync"},
            "Grim Resync"
    );

    @Setting
    public static final FloatValue grimSpeed = new FloatValue(
            "Grim Speed", 0.275f, 0f, 0.32f,
            () -> mode.get().equalsIgnoreCase("grim 1.9-1.18.1"));

    @Setting
    public static final FloatValue grimTimerSpeed = new FloatValue(
            "Grim Timer Speed", 1f, 0.1f, 10f, "x",
            () -> mode.get().equalsIgnoreCase("grim 1.9-1.18.1"));

    @Setting
    public static final BooleanValue grimSlowFall = new BooleanValue(
            "Grim Slow Fall", false,
            () -> mode.get().equalsIgnoreCase("grim 1.9-1.18.1"));

    @Setting
    public static final FloatValue grimResyncSpeed = new FloatValue(
            "Grim Resync Speed", 20f, 4f, 80f,
            () -> mode.get().equalsIgnoreCase("grim resync"));

    @Setting
    public static final BooleanValue grimResyncHover = new BooleanValue(
            "Grim Resync Hover", true,
            () -> mode.get().equalsIgnoreCase("grim resync"));

    @Setting
    public static final BooleanValue grimResyncAutoJump = new BooleanValue(
            "Grim Resync Auto Jump", true,
            () -> mode.get().equalsIgnoreCase("grim resync"));

    private FlyEvent currentMode;
    private String activeMode;

    private static boolean flyOverridden() {
        return ModuleManager.getModuleState(FlyModule.class);
    }

    @Override
    public String description() {
        return "Standalone GrimAC fly bypasses";
    }

    @Override
    public String tag() {
        return mode.get();
    }

    @Override
    public void onEnable() {
        FlyModule flyModule = ModuleManager.getModule(FlyModule.class);
        if (flyModule != null && flyModule.tempEnabled)
            flyModule.setState(false);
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
        if (selected.equalsIgnoreCase("Grim 1.9-1.18.1")) {
            currentMode = new Grim19To1181Fly();
        } else if (selected.equalsIgnoreCase("Grim Resync")) {
            GrimResyncFly resync = new GrimResyncFly();
            currentMode = resync;
            resync.activate();
        }
    }

    private void deactivateCurrent() {
        if (currentMode instanceof Grim19To1181Fly fly)
            fly.disable();
        else if (currentMode instanceof GrimResyncFly)
            GrimResyncEngine.clearConfig(GrimResyncEngine.Source.FLY);
        currentMode = null;
        activeMode = null;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (!flyOverridden() && currentMode != null)
            currentMode.onUpdate(event);
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (!flyOverridden() && currentMode != null)
            currentMode.onMotion(event);
    }

    @Override
    public void onMove(MoveEvent event) {
        if (!flyOverridden() && currentMode != null)
            currentMode.onMove(event);
    }

    @Override
    public void onTick(TickEvent event) {
        if (flyOverridden()) {
            if (currentMode instanceof GrimResyncFly)
                GrimResyncEngine.clearConfig(GrimResyncEngine.Source.FLY);
            return;
        }
        syncMode();
        if (currentMode != null)
            currentMode.onTick(event);
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
        if (!flyOverridden() && currentMode != null)
            currentMode.onSendPacket(event);
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (!flyOverridden() && currentMode != null)
            currentMode.onReceivedPacket(event);
    }

    @Override
    public void onBlock(BlockEvent event) {
        if (!flyOverridden() && currentMode != null)
            currentMode.onBlock(event);
    }
}
