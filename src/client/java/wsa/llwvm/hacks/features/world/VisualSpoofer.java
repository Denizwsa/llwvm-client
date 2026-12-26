package wsa.llwvm.hacks.features.world;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.entity.PlayerUtil;
import wsa.llwvm.utils.input.Keys;

public class VisualSpoofer extends Module {

    public VisualSpoofer() {
        super("Visual Spoofer", ModuleCategory.World, Keys.KEY_UNKNOWN, false, false);
    }

    @Override
    public void onDisable() {
        PlayerUtil.INSTANCE.fullResetSpoofState();
    }

    @Override
    public void onEnable() {
    }
}
