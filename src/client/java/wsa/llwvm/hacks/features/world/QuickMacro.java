package wsa.llwvm.hacks.features.world;



import wsa.llwvm.events.features.KeyboardEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.value.KeyBindValue;
import wsa.llwvm.utils.value.TextValue;
import wsa.llwvm.utils.input.Keys;

public class QuickMacro extends Module {

    public QuickMacro() {
        super("Quick Macro", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private final KeyBindValue macroKey = new KeyBindValue("Macro Key", Keys.KEY_X);

    @Setting
    private final TextValue messageOrCommand = new TextValue("Message / Command", "");

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onKey(KeyboardEvent event) {
        if (mc.player == null) return;

        if (event.action == Keys.PRESS && event.key == macroKey.get()) {
            boolean commandMode = messageOrCommand.get().startsWith("/");
            if (commandMode) {
                mc.player.connection.sendCommand(messageOrCommand.get().substring(1));
            } else {
                mc.player.connection.sendChat(messageOrCommand.get());
            }
        }
    }
}
