package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.Client;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.input.Keys;

public class TrySex extends Module {

    public TrySex() {
        super("Try Sex", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
        if (Client.loaded) {
            ChatUtil.printChat("Do not use this module");
            this.toggle();
        }
    }
}
