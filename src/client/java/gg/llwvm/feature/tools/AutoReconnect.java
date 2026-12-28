package gg.llwvm.feature.tools;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.NotificationLog;
import gg.llwvm.gui.Theme;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;

/** Reconnects to the last server after an unexpected disconnect when enabled. */
public final class AutoReconnect {
    private static final long DELAY_MS = 3000L;
    private static final int MAX_ATTEMPTS = 3;
    private static ServerData lastData;
    private static ServerAddress lastAddress;
    private static long deadline;
    private static boolean pending;
    private static boolean armed;
    private static boolean joined;
    private static int attempts;

    private AutoReconnect() {}

    public static synchronized void capture(ServerAddress address, ServerData data) {
        if (address == null || data == null) return;
        lastAddress = ServerAddress.parseString(address.toString());
        lastData = data;
        pending = false;
        armed = false;
        gg.llwvm.feature.proxy.LlwvmProxies.setConnectHint(lastAddress.getHost());
    }

    /** Marks a successful world join so only real sessions auto-reconnect. */
    public static synchronized void markJoined() {
        joined = true;
        attempts = 0;
        pending = false;
    }

    public static synchronized void onDisconnected() {
        // init() runs again on window resize; only arm once per disconnect screen.
        if (armed || pending) return;
        armed = true;
        if (!LlwvmClient.AUTO_RECONNECT.get() || lastAddress == null || lastData == null) return;
        if (!joined || attempts >= MAX_ATTEMPTS) return;
        attempts++;
        pending = true;
        deadline = System.currentTimeMillis() + DELAY_MS;
        String msg = "Reconnecting to " + lastAddress.getHost() + " in " + (DELAY_MS / 1000) + "s";
        NotificationLog.add("Auto Reconnect", msg, true);
    }

    public static synchronized void cancel() {
        pending = false;
    }

    public static synchronized void reset() {
        pending = false;
        armed = false;
        joined = false;
        attempts = 0;
    }

    public static synchronized boolean isPending() {
        return pending;
    }

    public static synchronized long secondsLeft() {
        if (!pending) return 0L;
        return Math.max(0L, (deadline - System.currentTimeMillis() + 999L) / 1000L);
    }

    public static synchronized String lastServerLabel() {
        if (lastAddress == null) return "";
        return lastAddress.getHost() + (lastAddress.getPort() == 25565 ? "" : ":" + lastAddress.getPort());
    }

    public static void tick() {
        ServerAddress address;
        ServerData data;
        synchronized (AutoReconnect.class) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return;
            if (!(mc.gui.screen() instanceof DisconnectedScreen)) {
                pending = false;
                armed = false;
                return;
            }
            if (!pending) return;
            if (System.currentTimeMillis() < deadline) return;
            pending = false;
            address = lastAddress;
            data = lastData;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || address == null || data == null) return;
        NotificationLog.add("Auto Reconnect", "Reconnecting to " + address.getHost(), true);
        ConnectScreen.startConnecting(mc.gui.screen(), mc, address, data, false, null);
    }

    /** Countdown strip drawn on the disconnect screen while a reconnect is armed. */
    public static void renderOverlay(NVGU vg) {
        if (!isPending()) return;
        String text = "Reconnecting to " + lastServerLabel() + " in " + secondsLeft() + "s  ·  ESC to cancel";
        float w = NanoVGManager.getScaledScreenWidth();
        float h = NanoVGManager.getScaledScreenHeight();
        float fontSize = 11f;
        float tw = vg.textWidth(text, NVGFonts.INTER_MEDIUM.getIdentifier(), fontSize);
        float pw = tw + 32f;
        float ph = 28f;
        float x = (w - pw) / 2f;
        float y = h - 58f;
        Color panel = Theme.panel(235);
        vg.roundedRectangle(x, y, pw, ph, 14f, panel);
        vg.roundedRectangleBorder(x, y, pw, ph, 14f, 1f, Theme.line(220), org.nvgu.util.Border.INSIDE);
        vg.circle(x + 14f, y + ph / 2f, 3f, Theme.accent());
        vg.text(text, x + 24f, y + ph / 2f, Theme.text(), NVGFonts.INTER_MEDIUM.getIdentifier(),
                fontSize, Alignment.LEFT_MIDDLE);
    }
}
