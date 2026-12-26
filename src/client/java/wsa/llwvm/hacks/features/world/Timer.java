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
    public static final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Rounding Error"}, "Vanilla");

    @Setting
    private static final FloatValue speed = new FloatValue("Speed", 1.5f, 0.1f, 10f, "x", () -> mode.get().equalsIgnoreCase("vanilla"));

    @Setting
    private static final BooleanValue moveOnly = new BooleanValue("Move Only", false, () -> mode.get().equalsIgnoreCase("vanilla"));

    public Timer() {
        super("Timer", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
        TimerUtil.reset();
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
    }
}
