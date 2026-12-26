package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.input.Keys;

public class HUDHider extends Module {

    public HUDHider() {
        super("Hud Hider", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    public static final BooleanValue board = new BooleanValue("Scoreboard", true);

    @Setting
    public static final BooleanValue bos = new BooleanValue("Boss Bar", true);

    @Setting
    public static final BooleanValue bar = new BooleanValue("Action Bar", true);

    @Setting
    public static final BooleanValue titled = new BooleanValue("Title", true);

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
