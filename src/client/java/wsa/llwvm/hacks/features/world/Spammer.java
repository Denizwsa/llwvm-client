package wsa.llwvm.hacks.features.world;

import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.player.ChatCommands;
import wsa.llwvm.utils.math.MSTimer;
import wsa.llwvm.utils.math.RandomUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import wsa.llwvm.utils.value.TextValue;
import wsa.llwvm.utils.input.Keys;
import xyz.breadloaf.imguimc.customwindow.ModuleRenderable;

public class Spammer extends Module {
    @Setting
    private final ListValue mode = new ListValue("Mode", new String[]{"Normal"}, "Normal");

    @Setting
    private final TextValue message = new TextValue("Message", "cocaine", () -> mode.get().equalsIgnoreCase("normal"));

    @Setting
    private final IntValue delay = new IntValue("Delay", 1010, 0, 3000);

    @Setting
    private final TextValue firstChar = new TextValue("First Char", "");

    @Setting
    private final BooleanValue randomSuffix = new BooleanValue("Random Suffix", true);

    @Setting
    private final BooleanValue partyChatMode = new BooleanValue("Party Chat Mode", false);

    private final MSTimer delayTimer = new MSTimer();

    public Spammer() {
        super("Spammer", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public String tag() {
        return mode.get();
    }

    private void doFunctions() {
        if (mode.get().equalsIgnoreCase("normal")) {
            sendChat(message.get());
        }
    }

    private void sendChat(String message) {
        if (message == null) return;

        var player = mc.player;
        if (player == null) return;
        var connection = player.connection;
        String prefix = firstChar.get();
        boolean randomize = randomSuffix.get();

        if (partyChatMode.get()) {
            if (randomize)
                connection.sendCommand("pc " + prefix + message + " " + RandomUtil.randomString(3));
            else connection.sendCommand("pc " + prefix + message);
        } else {
            if (ModuleManager.getModuleState(ChatCommands.class) && message.startsWith(ChatCommands.prefix.get())) {
                String clearMessage = message.substring(ChatCommands.prefix.get().length());
                ModuleRenderable.executeCommand(clearMessage, true);
            } else if (message.startsWith("/")) {
                String clearMessage = message.substring(1);
                if (randomize)
                    connection.sendCommand(prefix + clearMessage + " " + RandomUtil.randomString(3));
                else connection.sendCommand(prefix + clearMessage);
            } else {
                if (randomize)
                    connection.sendChat(prefix + message + " " + RandomUtil.randomString(3));
                else connection.sendChat(prefix + message);
            }
        }
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) return;

        if (delayTimer.hasTimePassed(delay.get())) {
            doFunctions();
            delayTimer.reset();
        }
    }
}
