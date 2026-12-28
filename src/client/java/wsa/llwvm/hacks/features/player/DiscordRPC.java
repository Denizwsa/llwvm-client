package wsa.llwvm.hacks.features.player;

import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.Constants;
import wsa.llwvm.util.discord.DiscordPresence;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;

/** Discord rich presence (ported from the 1.21.11 Wsamiaw Discord RPC module). */
public class DiscordRPC extends Module {

    @Setting
    private final BooleanValue showUsername = new BooleanValue("Show Username", true);

    @Setting
    private final BooleanValue showServer = new BooleanValue("Show Server", true);

    @Setting
    private final BooleanValue showUptime = new BooleanValue("Show Uptime", true);

    private static final DiscordPresence PRESENCE = DiscordPresence.getInstance();

    private int generation;
    private int tickBudget;

    public DiscordRPC() {
        super("Discord RPC", ModuleCategory.Player, Keys.KEY_UNKNOWN, true, true);
    }

    @Override
    public String description() {
        return "Shows your game on your Discord profile";
    }

    @Override
    public void onEnable() {
        if (OpSec.isActive()) {
            PRESENCE.shutdown();
            return;
        }
        this.tickBudget = 0;
        int token = ++this.generation;
        Thread init = new Thread(() -> {
            if (token == this.generation) {
                boolean ok = PRESENCE.start(token, DiscordPresence.APPLICATION_ID);
                System.out.println("[Wsa] Discord RPC " + (ok ? "connected" : "unavailable") + " (Discord "
                    + (DiscordPresence.ipcSupported() ? "IPC" : "SDK") + ")");
            }
        }, "Discord-RPC-Init");
        init.setDaemon(true);
        init.start();
    }

    @Override
    public void onTick(TickEvent event) {
        if (OpSec.isActive() || !this.tempEnabled || !PRESENCE.isRunning()) {
            return;
        }
        if (++this.tickBudget < 20) {
            return;
        }
        this.tickBudget = 0;
        PRESENCE.update(this.details(), this.state());
    }

    private String details() {
        if (mc.player != null && mc.level != null) {
            if (mc.hasSingleplayerServer()) {
                return "Playing Singleplayer";
            }
            ServerData server = mc.getCurrentServer();
            if (this.showServer.value && server != null && server.ip != null && !server.ip.isEmpty()) {
                return "Playing on " + server.ip;
            }
            return "Playing multiplayer";
        }
        if (mc.gui.screen() != null && !(mc.gui.screen() instanceof TitleScreen)) {
            return "In Menu";
        }
        return "Main Menu";
    }

    private String state() {
        StringBuilder builder = new StringBuilder();
        if (this.showUsername.value && mc.player != null) {
            builder.append(mc.getUser().getName());
        }
        if (this.showUptime.value) {
            String uptime = PRESENCE.uptime();
            if (!uptime.isEmpty()) {
                if (builder.length() > 0) {
                    builder.append(" \u00b7 ");
                }
                builder.append(uptime);
            }
        }
        return builder.length() > 0 ? builder.toString() : Constants.CLIENT_NAME + " " + Constants.CLIENT_VERSION;
    }

    @Override
    public void onDisable() {
        ++this.generation;
        PRESENCE.shutdown();
    }
}
