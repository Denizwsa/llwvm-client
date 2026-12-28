package wsa.llwvm.opsec;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import wsa.llwvm.Client;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.utils.ChatUtil;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Chat/toast notifications for OpSec detections. */
public final class OpSecAlerts {
    private OpSecAlerts() {}

    private static final Map<String, Long> COOLDOWNS = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 5000L;

    public static void alert(String key, String message) {
        if (!OpSec.isActive() || message == null) return;
        boolean chat = OpSec.alertsEnabled();
        boolean toast = OpSec.toastsEnabled();
        if (!chat && !toast) return;

        long now = System.currentTimeMillis();
        Long last = COOLDOWNS.get(key);
        if (last != null && now - last < COOLDOWN_MS) return;
        if (COOLDOWNS.size() > 128) COOLDOWNS.clear();
        COOLDOWNS.put(key, now);

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (chat) ChatUtil.printModifiedChat(Component.literal("[OpSec] " + message));
            if (toast && Client.notificationManager != null) {
                Client.notificationManager.addNotification("OpSec", message);
            }
        });
    }
}
