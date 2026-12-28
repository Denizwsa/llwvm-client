package gg.llwvm;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.EventBus;
import gg.llwvm.gui.ClickGui;
import gg.llwvm.gui.Hud;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Entrypoint for our NanoVG UI layer on top of the wsa.llwvm core. */
public final class LlwvmClient implements ClientModInitializer {
    public static final String MOD_ID = "llwvm";
    public static final EventBus BUS = new EventBus();

    public static final Setting.Key GUI_KEY = new Setting.Key("ClickGUI key", InputConstants.KEY_RSHIFT);
    public static final Setting.Key ACCOUNT_SWITCH_KEY = new Setting.Key("Account switcher key", InputConstants.KEY_F6);
    public static final Setting.Bool AUTO_RECONNECT = new Setting.Bool("Auto reconnect", true);
    // False by default so the ported 1.21.11 Interface HUD (scoreboard, target hud,
    // watermark, etc.) is active. Enabling this switches to our own NanoVG HUD.
    public static final Setting.Bool HUD_ENABLED = new Setting.Bool("Llwvm HUD", false);

    private static ClickGui clickGui;
    private static Hud hud;

    @Override
    public void onInitializeClient() {
        gg.llwvm.gui.Theme.load();
        ConfigManager.load();
        clickGui = new ClickGui();
        hud = new Hud();
    }

    public static ClickGui clickGui() { return clickGui; }
    public static Hud hud() { return hud; }

    public static void clientGuiClose(Screen screen) {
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
}
