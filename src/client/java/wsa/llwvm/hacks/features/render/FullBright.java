package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.world.CaveFinder;
import wsa.llwvm.hacks.features.world.Xray;
import wsa.llwvm.utils.input.Keys;

public class FullBright extends Module {
    public FullBright() {
        super("Full Bright", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, false);
    }

    public static boolean isBrightening() {
        return ModuleManager.getModuleState(Xray.class) || ModuleManager.getModuleState(CaveFinder.class) || ModuleManager.getModuleState(FullBright.class);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }
}
