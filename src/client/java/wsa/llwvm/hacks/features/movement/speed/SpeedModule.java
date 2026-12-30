package wsa.llwvm.hacks.features.movement.speed;

import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.speed.features.*;
import wsa.llwvm.utils.math.TimerUtil;
import wsa.llwvm.utils.move.MovementUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import com.mojang.blaze3d.platform.InputConstants;
import wsa.llwvm.utils.input.Keys;

public class SpeedModule extends Module {

    public SpeedModule() {
        super("Speed", ModuleCategory.Movement, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private static final ListValue speedMode = new ListValue(
            "Speed Mode",
            new String[]{"Vanilla", "Smooth Vanilla", "Hypixel NCP Hop", "Modern MMC", "5b5t", "Boost", "Flag Boost", "NCP", "Watchdog Legacy","Verus", "Vulcan", "Vulcan Old", "Miniblox", "Grim", "Grim Resync", "Burst"},
            "Vanilla"
    );

    @Setting
    public static final BooleanValue disableBobbing = new BooleanValue("Disable Bobbing", false);

    @Setting
    public static final FloatValue burstBps = new FloatValue("Target BPS", 10f, 5f, 15f, "bps", () -> speedMode.get().equalsIgnoreCase("burst"));

    @Setting
    public static final FloatValue grimResyncSpeed = new FloatValue("Grim Resync Speed", 20f, 4f, 80f, () -> speedMode.get().equalsIgnoreCase("grim resync"));

    @Setting
    public static final BooleanValue grimResyncHover = new BooleanValue("Grim Resync Hover", true, () -> speedMode.get().equalsIgnoreCase("grim resync"));

    @Setting
    public static final BooleanValue grimResyncAutoJump = new BooleanValue("Grim Resync Auto Jump", true, () -> speedMode.get().equalsIgnoreCase("grim resync"));

    public static boolean shouldDisableBobbing() {
        return disableBobbing.get() && ModuleManager.getModuleState(SpeedModule.class);
    }

    private static final SpeedModeManager speedModeManager = new SpeedModeManager(speedMode);

    // Identify
    @Setting
    public static final FloatValue vanillaSpeed = new FloatValue("Speed", 1f, 0.1f, 10f, () -> speedMode.get().equalsIgnoreCase("vanilla") || speedMode.get().equalsIgnoreCase("smooth vanilla") || speedMode.get().equalsIgnoreCase("flag boost"));

    // Vanilla
    @Setting
    public static final BooleanValue vanillaAutoBHop = new BooleanValue("Auto BHop", true, () -> speedMode.get().equalsIgnoreCase("vanilla"));

    // Vulcan Old
    @Setting
    public static final ListValue vulcan2Mode = new ListValue("Vulcan Old Mode", new String[]{"BHop", "LowHop", "Ground", "YPort"}, "BHop", () -> speedMode.get().equalsIgnoreCase("vulcan old"));

    public static void onEnableFunctions() {
        if (speedModeManager.currentMode instanceof GrimResyncSpeed grimResyncSpeed)
            grimResyncSpeed.activate();
        else if (speedModeManager.currentMode instanceof VulcanOldSpeed)
            VulcanOldSpeed.reset();
        else if (speedModeManager.currentMode instanceof WatchdogLegacySpeed)
            WatchdogLegacySpeed.enable();
    }

    public static void onDisableFunctions() {
        wsa.llwvm.hacks.features.movement.GrimResyncEngine.clearConfig(
                wsa.llwvm.hacks.features.movement.GrimResyncEngine.Source.SPEED);
        if (speedModeManager.currentMode instanceof VanillaSpeed) {
            if (mc.player != null)
                MovementUtil.stopMoving();
            VanillaSpeed.cancelledOnce = false;
        } else if (speedModeManager.currentMode instanceof FlagBoostSpeed) {
            FlagBoostSpeed.tick1 = 0;
            if (mc.player != null)
                MovementUtil.stopXZ();
        } else if (speedModeManager.currentMode instanceof MinibloxSpeed) {
            if (mc.player != null)
                MovementUtil.stopMoving();
        } else if (speedModeManager.currentMode instanceof HypixelNCPHopSpeed) {
            HypixelNCPHopSpeed.canLowHop = false;
        } else if (speedModeManager.currentMode instanceof VulcanOldSpeed) {
            if (SpeedModule.vulcan2Mode.get().equalsIgnoreCase("ground") && mc.player != null)
                VulcanOldSpeed.strafe(MovementUtil.getBaseMoveSpeed(0.2873) * 0.6 - 0.02);

            VulcanOldSpeed.reset();
        } else if (speedModeManager.currentMode instanceof NCPSpeed) {
            if (mc.player != null)
                MovementUtil.stopMoving();
        } else if (speedModeManager.currentMode instanceof WatchdogLegacySpeed) {
            WatchdogLegacySpeed.reset();
            TimerUtil.reset();
            if (mc.player != null)
                MovementUtil.stopMoving();
        } else if (speedModeManager.currentMode instanceof VerusSpeed) {
            if (mc.player != null)
                MovementUtil.stopMoving();
        } else if (speedModeManager.currentMode instanceof BoostSpeed) {
            if (mc.player != null)
                MovementUtil.stopMoving();
            BoostSpeed.boostSpeed = 0f;
        } else if (speedModeManager.currentMode instanceof FiveBFiveTSpeed) {
            if (mc.player != null)
                MovementUtil.stopMoving();
            TimerUtil.reset();
        } else if (speedModeManager.currentMode instanceof BurstSpeed) {
            BurstSpeed.reset();
        }

        if (mc.player != null) {
            mc.options.keyJump.setDown(InputConstants.isKeyDown(InputConstants.getKey(mc.options.keyJump.saveString()).getValue()));
        }
    }

    @Override
    public String tag() {
        return speedMode.get();
    }

    @Override
    public void onDisable() {
        onDisableFunctions();
    }

    @Override
    public void onEnable() {
        speedModeManager.syncMode();
        onEnableFunctions();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        speedModeManager.onUpdate(event);
    }

    @Override
    public void onMotion(MotionEvent event) {
        speedModeManager.onMotion(event);
    }

    @Override
    public void onTick(TickEvent event) {
        speedModeManager.onTick(event);
    }

    @Override
    public void onMove(MoveEvent event) {
        speedModeManager.onMove(event);
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
        speedModeManager.onSendPacket(event);
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        speedModeManager.onReceivedPacket(event);
    }
}
