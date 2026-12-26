package wsa.llwvm.hacks.features.combat;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.network.ServerTps;

public class TPSSync extends Module {

    public TPSSync() {
        super("TPS Sync", ModuleCategory.Combat, Keys.KEY_UNKNOWN, false, false);
    }

    public static float applyAttackDelay(float delay) {
        if (!ModuleManager.getModuleState(TPSSync.class))
            return delay;

        return delay * (20.0F / ServerTps.tps());
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
