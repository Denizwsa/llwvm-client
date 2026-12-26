package wsa.llwvm.hacks.features.world;

import wsa.llwvm.events.features.KeyboardEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.screen.MapScreen;
import wsa.llwvm.utils.input.Keys;

public class WorldMap extends Module {

    public WorldMap() {
        super("World Map", ModuleCategory.World, Keys.KEY_HOME, false, false);
    }

    @Override
    public String description() {
        return "HOME = Code 74 (Default)";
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
    public void onKey(KeyboardEvent event) {
        if (mc.player == null || mc.level == null || event.key != key || event.action != Keys.PRESS) return;

        if (mc.gui.screen() instanceof MapScreen screen)
            screen.onClose();
        else if (mc.gui.screen() == null)
            mc.gui.setScreen(new MapScreen(mc.level, mc.player.getX(), mc.player.getZ()));
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
