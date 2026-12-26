package gg.llwvm.module;

import gg.llwvm.core.Module;

/** Matches 1.21.11's WidelyPutin module (present in registry, no active behavior). */
public final class WidelyPutin extends Module {
    public WidelyPutin() {
        super("WidelyPutin", Category.RENDER, 0);
        keybind.visible = false;
    }

    @Override protected void onEnable() {}
    @Override protected void onDisable() {}
}
