package gg.llwvm;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Module;
import gg.llwvm.core.ModuleManager;
import gg.llwvm.core.RotationManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.EventBus;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import gg.llwvm.gui.ClickGui;
import gg.llwvm.gui.Hud;
import gg.llwvm.utils.nanovg.NanoVGManager;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;

/** Entrypoint and global state for Llwvm Client. */
public final class LlwvmClient implements ClientModInitializer {
    public static final String MOD_ID = "llwvm";
    public static final EventBus BUS = new EventBus();

    public static final Setting.Key GUI_KEY = new Setting.Key("ClickGUI key", InputConstants.KEY_RSHIFT);
    public static final Setting.Bool HUD_ENABLED = new Setting.Bool("HUD", true);

    public static NanoVGManager nanoVgManager;
    private static ClickGui clickGui;
    private static Hud hud;
    private static final Map<Module, Boolean> PREVIOUS_KEY_DOWN = new HashMap<>();
    private static boolean prevGuiKey;

    @Override
    public void onInitializeClient() {
        nanoVgManager = new NanoVGManager();
        ModuleManager.init();
        ConfigManager.load();
        BUS.subscribeAll(RotationManager.class);
        BUS.subscribeAll(this);
        clickGui = new ClickGui();
        hud = new Hud();
    }

    public static ClickGui clickGui() { return clickGui; }
    public static Hud hud() { return hud; }

    public static void clientGuiClose(net.minecraft.client.gui.screens.Screen screen) {
        Minecraft.getInstance().gui.setScreen(null);
    }

    public static void toggleGui() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() == clickGui) {
            mc.gui.setScreen(null);
        } else if (mc.player != null) {
            mc.gui.setScreen(clickGui);
        }
    }

    @Subscribe
    public void onPreTick(Events.PreTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null || mc.options == null) return;
        boolean guiDown = GUI_KEY.isDown();
        if (guiDown && !prevGuiKey) toggleGui();
        prevGuiKey = guiDown;

        boolean inGuiOrGame = mc.gui.screen() == null || mc.gui.screen() == clickGui;
        for (Module module : ModuleManager.all()) {
            int key = module.keybind.get();
            if (key <= 0) continue;
            boolean down = InputConstants.isKeyDown(key);
            boolean prev = PREVIOUS_KEY_DOWN.getOrDefault(module, false);
            if (down && !prev && inGuiOrGame && !GUI_KEY.isDown()) {
                module.toggle();
                ConfigManager.save();
            }
            PREVIOUS_KEY_DOWN.put(module, down);
        }
    }
}
