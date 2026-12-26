package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;

/**
 * Low-end switch: while enabled, Wsamiaw glass/blur panels are drawn flat,
 * which is much cheaper on weak GPUs.
 */
public class Performance extends Module {

    public Performance() {
        super("Performance", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Disables glass/blur effects for low-end systems";
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
