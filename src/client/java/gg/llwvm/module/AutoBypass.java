package gg.llwvm.module;

import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/** Chat-triggered auto bypass / auto rejoin / auto auth, ported from 1.21.11. */
public final class AutoBypass extends Module {
    private final Setting.Mode mode = mode("Mode", "Hypixel",
            "Hypixel", "Cubecraft", "Purple Prison", "Auth Me");
    private final Setting.Text password = add(new Setting.Text("Password", "aaaaaaaa"));

    private String neededCommand;
    private String neededClickCommand;

    public AutoBypass() {
        super("AutoBypass", Category.COMBAT, 0);
        keybind.visible = false;
    }

    @Override protected void onEnable() {
        neededCommand = null;
        neededClickCommand = null;
    }

    @Override protected void onDisable() {
        neededCommand = null;
        neededClickCommand = null;
    }

    @Subscribe(priority = 0)
    public void onReceive(Events.ReceivePacketEvent event) {
        if (neededCommand != null || neededClickCommand != null
                || !(event.packet instanceof ClientboundSystemChatPacket chat) || chat.overlay()) return;
        String message = chat.content().getString();
        switch (mode.get().toLowerCase(Locale.ROOT)) {
            case "hypixel" -> {
                if (message.contains("You were spawned in Limbo.")
                        || message.contains("You are AFK. Move around to return from AFK.")) {
                    neededCommand = "lobby";
                } else if (message.contains("You won! Want to play again?")
                        || message.contains("You died! Want to play again?")) {
                    ClickEvent.RunCommand run = findClickHereCommand(chat.content());
                    if (run != null) neededClickCommand = run.command();
                }
            }
            case "cubecraft" -> {
                if (message.contains("Thank you for playing")) neededCommand = "playagain now";
            }
            case "purple prison" -> {
                if (message.contains("ALERT! Your inventory is full (Use /sell)")) neededCommand = "sell";
            }
            case "auth me" -> {
                if (message.contains("login")) neededCommand = "login " + password.get();
                else if (message.contains("register")) neededCommand = "register " + password.get() + " " + password.get();
            }
        }
    }

    @Subscribe(priority = 0)
    public void onPreTick(Events.PreTickEvent event) {
        var conn = Minecraft.getInstance().getConnection();
        if (conn == null) return;
        if (neededClickCommand != null) {
            conn.sendUnattendedCommand(neededClickCommand.startsWith("/")
                    ? neededClickCommand.substring(1) : neededClickCommand, Minecraft.getInstance().gui.screen());
            neededClickCommand = null;
        } else if (neededCommand != null) {
            conn.sendCommand(neededCommand);
            neededCommand = null;
        }
    }

    private static ClickEvent.RunCommand findClickHereCommand(Component message) {
        List<Component> parts = new ArrayList<>();
        message.visitUnbounded((style, contents) -> {
            if (!contents.isEmpty()) parts.add(Component.literal(contents).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        ClickEvent.RunCommand first = null;
        for (Component part : parts) {
            if (!(part.getStyle().getClickEvent() instanceof ClickEvent.RunCommand command)) continue;
            if (part.getString().toLowerCase(Locale.ROOT).contains("click here")) return command;
            if (first == null) first = command;
        }
        return first;
    }
}
