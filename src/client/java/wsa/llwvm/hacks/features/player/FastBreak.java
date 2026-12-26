package wsa.llwvm.hacks.features.player;

import wsa.llwvm.events.features.CancelBlockBreakingEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.input.Keys;

public class FastBreak extends Module {

    public FastBreak() {
        super("Fast Break", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private static final FloatValue multiplier = new FloatValue("Multiplier", 1.4f, 0.1f, 3f);

    @Setting
    private static final BooleanValue noBreakCooldown = new BooleanValue("No Break Cooldown", false);

    @Setting
    private final BooleanValue noBreakReset = new BooleanValue("No Break Reset", false);

    public static float hookFastBreak(float original) {
        if (ModuleManager.getModuleState(FastBreak.class) && original <= 18) {
            return Math.min(18, original * multiplier.get());
        }

        return original;
    }

    public static boolean isNoBreakCooldownActive() {
        return ModuleManager.getModuleState(FastBreak.class) && noBreakCooldown.get();
    }

    @Override
    public void onCancelBlockBreaking(CancelBlockBreakingEvent event) {
        if (noBreakReset.get())
            event.cancel();
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }
}
