package gg.llwvm.feature.tools;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.feature.grim.BypassLab;
import gg.llwvm.feature.grim.GrimFeedback;
import gg.llwvm.feature.profile.ServerProfiles;
import gg.llwvm.gui.CommandPaletteScreen;
import gg.llwvm.gui.QuickAccountScreen;
import net.minecraft.client.Minecraft;
import wsa.llwvm.Client;
import wsa.llwvm.events.EventListener;
import wsa.llwvm.events.features.KeyboardEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.utils.input.Keys;

/** Global client systems: palette shortcut, quick account switcher, profiles, reconnect, lab, feedback. */
public final class Systems implements EventListener {
    private static final Systems INSTANCE = new Systems();
    private static boolean registered;

    private Systems() {}

    public static void start() {
        if (Client.eventManager == null || registered) return;
        Client.eventManager.register(INSTANCE);
        registered = true;
    }

    public static void stop() {
        if (Client.eventManager == null || !registered) return;
        Client.eventManager.unregister(INSTANCE);
        registered = false;
    }

    @Override
    public void onKey(KeyboardEvent event) {
        if (event.action != Keys.PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        boolean ctrl = InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
        if (ctrl && event.key == InputConstants.KEY_K) {
            if (!(mc.gui.screen() instanceof CommandPaletteScreen)) CommandPaletteScreen.open();
            return;
        }

        int switchKey = LlwvmClient.ACCOUNT_SWITCH_KEY.get();
        if (switchKey != Keys.KEY_UNKNOWN && switchKey != 0 && event.key == switchKey
                && !(mc.gui.screen() instanceof QuickAccountScreen)
                && !(mc.gui.screen() instanceof CommandPaletteScreen)) {
            QuickAccountScreen.open();
        }
    }

    @Override
    public void onWorld(WorldEvent event) {
        AutoReconnect.markJoined();
    }

    @Override
    public void onTick(TickEvent event) {
        AutoReconnect.tick();
        ServerProfiles.tick();
        BypassLab.onTick();
        GrimFeedback.tick();
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        GrimFeedback.onPacket(event.packet);
    }
}
