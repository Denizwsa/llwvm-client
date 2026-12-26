package wsa.llwvm.hacks.features.player;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.value.TextValue;
import wsa.llwvm.utils.input.Keys;

public class ChatCommands extends Module {

    @Setting
    public static final TextValue prefix = new TextValue("Command Prefix", ".");

    @Setting
    public static final TextValue ircPrefix = new TextValue("IRC Prefix", "@");

    public ChatCommands() {
        super("Chat Commands", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, false);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public boolean isLocked() {
        return true;
    }

    @Override
    public void onEnable() {
    }

}
