package wsa.llwvm.hacks.features.world;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.FindReporter;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import java.util.regex.Pattern;

/**
 * DonutSMP combat-tag and claim notifications.
 */
public class ServerAlerts extends Module {
    private static final Pattern COMBAT_TAG_PATTERN = Pattern.compile(
            "\\b(?:in combat|combat[ -]tagged|combat tag|tagged for combat|out of combat)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CLAIM_PATTERN = Pattern.compile(
            "\\b(?:entered (?:a |the )?(?:claim|region)|left (?:a |the )?(?:claim|region)|(?:cannot|can't|may not) build|(?:land|area|region) is protected|claim alert)\\b",
            Pattern.CASE_INSENSITIVE);

    @Setting
    private final BooleanValue donutsmpOnly = new BooleanValue("DonutSMP only", false);
    @Setting
    private final BooleanValue combatTagMonitor = new BooleanValue("Combat Tag Monitor", true);
    @Setting
    private final BooleanValue claimAlerts = new BooleanValue("Claim Alerts", true);

    private String lastAlertText;
    private long lastAlertMillis;

    public ServerAlerts() {
        super("Server Alerts", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Combat-tag and claim alerts";
    }

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    @Override
    public void onWorld(WorldEvent event) {
        reset();
    }

    private void reset() {
        lastAlertText = null;
        lastAlertMillis = 0L;
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (event == null || !(event.packet instanceof ClientboundSystemChatPacket packet))
            return;
        ClientLevel world = mc.level;
        String text = packet.content().getString().strip();
        if (world == null || text.isBlank())
            return;
        if (mc.isSameThread())
            checkMessage(world, text);
        else
            mc.execute(() -> checkMessage(world, text));
    }

    private void checkMessage(ClientLevel world, String text) {
        if (!tempEnabled || mc.level != world)
            return;
        if (donutsmpOnly.get() && !FindReporter.onDonut())
            return;
        long now = System.currentTimeMillis();
        if (text.equals(lastAlertText) && now - lastAlertMillis < 8000L)
            return;
        if (combatTagMonitor.get() && COMBAT_TAG_PATTERN.matcher(text).find()) {
            notify("Combat status", text);
            lastAlertText = text;
            lastAlertMillis = now;
        } else if (claimAlerts.get() && CLAIM_PATTERN.matcher(text).find()) {
            notify("Claim status", text);
            lastAlertText = text;
            lastAlertMillis = now;
        }
    }

    private void notify(String title, String text) {
        if (Client.notificationManager != null)
            Client.notificationManager.addNotification(title, text);
    }
}
