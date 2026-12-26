package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.ListValue;

public class ClickGui extends Module {

    public ClickGui() {
        super("Click Gui", ModuleCategory.Render, Keys.KEY_RIGHT_SHIFT, false, false);
    }

    /** Internal ImGui window theme only; not exposed as a ClickGui mode. */
    @Setting
    public static final ListValue theme = new ListValue(
            "Theme",
            new String[]{"Dark", "Classic", "Light"},
            "Dark"
    );

    public static int getOpenGuiKey() {
        ClickGui clickGui = ModuleManager.getModule(ClickGui.class);
        return clickGui != null ? clickGui.key : Keys.KEY_UNKNOWN;
    }

    @Override
    public String description() {
        return "RIGHT_SHIFT = Code 344 (Default)";
    }

    @Override
    public boolean isBindable() {
        return true;
    }

    @Override
    public boolean isLocked() {
        return true;
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
