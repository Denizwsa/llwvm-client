package gg.llwvm.module;

import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;

/** 1.21.11 LegacyRenderer: Hide Attack Sounds behavior (1.8.9 visual pack not ported). */
public final class LegacyRenderer extends Module {
    private final Setting.Bool hideAttackSounds = bool("Hide Attack Sounds", true);

    public LegacyRenderer() {
        super("LegacyRenderer", Category.RENDER, 0);
        keybind.visible = false;
    }

    @Override protected void onEnable() {}
    @Override protected void onDisable() {}

    @Subscribe(priority = 100)
    public void onReceive(Events.ReceivePacketEvent event) {
        if (!hideAttackSounds.get() || !(event.packet instanceof ClientboundSoundPacket sound)) return;
        var loc = sound.getSound().value().location();
        String path = loc.getPath();
        if (loc.getNamespace().equals("minecraft") && path.startsWith("entity.player.attack")) {
            event.cancel();
        }
    }
}
