package wsa.llwvm.hacks.features.world;

import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.math.TimerUtil;
import wsa.llwvm.utils.move.MovementUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import wsa.llwvm.utils.input.Keys;

import java.util.Locale;

public class Timer extends Module {

    @Setting
    public static final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Rounding Error", "Grim Negative"}, "Vanilla");

    @Setting
    private static final FloatValue speed = new FloatValue("Speed", 1.5f, 0.1f, 10f, "x", () -> mode.get().equalsIgnoreCase("vanilla"));

    @Setting
    private static final BooleanValue moveOnly = new BooleanValue("Move Only", false, () -> mode.get().equalsIgnoreCase("vanilla"));

    @Setting
    private static final FloatValue grimSpeed = new FloatValue("Grim Speed", 0.85f, 0.5f, 0.95f, "x", () -> mode.get().equalsIgnoreCase("grim negative"));

    // GrimAC NegativeTimer only flags once accumulated lag passes its clock
    // drift (1200ms default) and resets the balance on near-still (0.03)
    // movement. Mirror that budget client-side: slow down only in the
    // knockback window, never spend more than 900ms of lag, and refill the
    // budget when the player barely moves (same reset Grim uses).
    private static double grimLagMs;
    private static int grimTicksSinceHurt = 99;
    private static double grimLastX;
    private static double grimLastZ;
    private static boolean grimHasLastPos;

    public Timer() {
        super("Timer", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
        TimerUtil.reset();
        grimLagMs = 0.0;
        grimTicksSinceHurt = 99;
        grimHasLastPos = false;
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onTick(TickEvent event) {
        if (mode.get().toLowerCase(Locale.ROOT).equals("vanilla")) {
            if (moveOnly.get() && !MovementUtil.isMoving())
                TimerUtil.reset();
            else TimerUtil.timerSpeed = speed.get();
        }

        if (mode.get().toLowerCase(Locale.ROOT).equals("rounding error")) {
            TimerUtil.timerSpeed = 1.0075f;
        }

        if (mode.get().toLowerCase(Locale.ROOT).equals("grim negative")) {
            var player = mc.player;
            if (player == null) {
                TimerUtil.timerSpeed = 1.0f;
                return;
            }
            if (player.hurtTime > 0) grimTicksSinceHurt = 0;
            else grimTicksSinceHurt++;

            // Near-still tick refills the budget, mirroring GrimAC's
            // lastPointThree balance reset.
            if (grimHasLastPos) {
                double dx = player.getX() - grimLastX;
                double dz = player.getZ() - grimLastZ;
                if (dx * dx + dz * dz < 0.03 * 0.03) grimLagMs = 0.0;
            }
            grimLastX = player.getX();
            grimLastZ = player.getZ();
            grimHasLastPos = true;

            float speed = grimSpeed.get();
            double lagPerTick = (1.0 / speed - 1.0) * 50.0;
            if (grimTicksSinceHurt <= 12 && grimLagMs + lagPerTick <= 900.0) {
                TimerUtil.timerSpeed = speed;
                grimLagMs += lagPerTick;
            } else {
                TimerUtil.timerSpeed = 1.0f;
            }
        }
    }
}
