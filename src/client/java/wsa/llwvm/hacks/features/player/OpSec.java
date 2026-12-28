package wsa.llwvm.hacks.features.player;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.util.discord.DiscordPresence;
import wsa.llwvm.utils.input.Keys;

/** Privacy / stream-safe blackout: hides client HUD, branding and visual modules. */
public class OpSec extends Module {

    public OpSec() {
        super("OpSec", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, false);
    }

    @Override
    public String description() {
        return "Hides client HUD, branding and visual modules";
    }

    public static boolean isActive() {
        return ModuleManager.getModuleState(OpSec.class);
    }

    @Override
    public void onEnable() {
        DiscordPresence.getInstance().shutdown();
    }

    @Override
    public void onDisable() {
        DiscordRPC rpc = ModuleManager.getModule(DiscordRPC.class);
        if (rpc != null && rpc.tempEnabled)
            rpc.onEnable();
    }
}
