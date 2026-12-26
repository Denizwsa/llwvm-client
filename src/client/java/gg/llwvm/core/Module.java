package gg.llwvm.core;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.event.EventBus;
import java.util.ArrayList;
import java.util.List;

/** Base class for every feature module. */
public abstract class Module {
    public enum Category { COMBAT, MOVEMENT, PLAYER, RENDER, EXPLOIT, WORLD }

    public final String name;
    public final Category category;
    public final Setting.Key keybind;
    public final List<Setting<?>> settings = new ArrayList<>();
    private boolean enabled;

    protected Module(String name, Category category, int defaultKey) {
        this.name = name;
        this.category = category;
        this.keybind = add(new Setting.Key("Keybind", defaultKey));
    }

    protected <T extends Setting<?>> T add(T setting) {
        settings.add(setting);
        return setting;
    }

    protected Setting.Bool bool(String name, boolean def) { return add(new Setting.Bool(name, def)); }
    protected Setting.Number num(String name, double def, double min, double max, double step) {
        return add(new Setting.Number(name, def, min, max, step));
    }
    protected Setting.Mode mode(String name, String def, String... options) {
        return add(new Setting.Mode(name, def, options));
    }
    protected Setting.Color color(String name, int argb) { return add(new Setting.Color(name, argb)); }

    public boolean isEnabled() { return enabled; }

    public void setEnabled(boolean state) {
        if (enabled == state) return;
        enabled = state;
        if (enabled) {
            onEnable();
            LlwvmClient.BUS.subscribeAll(this);
        } else {
            LlwvmClient.BUS.unsubscribe(this);
            onDisable();
        }
    }

    public void toggle() { setEnabled(!enabled); }

    /** Register event subscriptions here; called when the module is enabled. */
    protected abstract void onEnable();

    protected abstract void onDisable();
}
