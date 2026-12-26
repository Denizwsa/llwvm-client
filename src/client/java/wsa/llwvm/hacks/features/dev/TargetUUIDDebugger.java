package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.ChatUtil;
import net.minecraft.world.entity.Entity;
import wsa.llwvm.utils.input.Keys;

public class TargetUUIDDebugger extends Module {

    public TargetUUIDDebugger() {
        super("Target UUID Debugger", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onAttack(AttackEvent event) {
        Entity target = event.entity;
        if (target == null) return;
        ChatUtil.printChat(target.getUUID() + "");
    }
}
