package wsa.llwvm.hacks.features.render;



import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ListValue;
import wsa.llwvm.utils.input.Keys;


public class WorldTime extends Module {

    public WorldTime() {
        super("World Time", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, false);
    }

    @Setting
    private static final ListValue time = new ListValue(
            "Time of Day",
            new String[]{"Day", "Night", "Midnight", "Sunrise"},
            "Midnight"
    );

    @Setting
    public static final BooleanValue clearWeather = new BooleanValue("Clear Weather", true);

    private static final Long[] TIME_TICKS = {1000L, 13000L, 18000L, 0L};

    public static Long getActiveTimeTicks() {
        if (!ModuleManager.getModuleState(WorldTime.class) || mc.level == null)
            return null;

        int index = time.getCurrentIndex();
        return index >= 0 && index < TIME_TICKS.length ? TIME_TICKS[index] : null;
    }

    public static boolean shouldClearWeather() {
        return ModuleManager.getModuleState(WorldTime.class) && clearWeather.get();
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
