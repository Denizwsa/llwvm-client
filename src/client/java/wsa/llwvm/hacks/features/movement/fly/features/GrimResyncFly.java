package wsa.llwvm.hacks.features.movement.fly.features;

import net.minecraft.client.player.LocalPlayer;
import wsa.llwvm.events.features.BlockEvent;
import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.events.features.MoveEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.SendPacketEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.GrimResyncEngine;
import wsa.llwvm.hacks.features.movement.fly.FlyEvent;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;

public class GrimResyncFly implements FlyEvent {
    @Override
    public String getName() {
        return "Grim Resync";
    }

    public void activate() {
        if (mc.player == null) return;
        pushConfig();
    }

    private static void pushConfig() {
        GrimResyncEngine.updateConfig(
                GrimResyncEngine.Source.FLY,
                FlyModule.grimResyncSpeed.get(),
                FlyModule.grimResyncHover.get(),
                FlyModule.grimResyncAutoJump.get(),
                false,
                () -> {
                    FlyModule module = ModuleManager.getModule(FlyModule.class);
                    if (module != null) module.setState(false);
                }
        );
    }

    @Override
    public void onUpdate(UpdateEvent event) {
    }

    @Override
    public void onMotion(MotionEvent event) {
    }

    @Override
    public void onMove(MoveEvent event) {
    }

    @Override
    public void onTick(TickEvent event) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        pushConfig();
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
    }

    @Override
    public void onBlock(BlockEvent event) {
    }
}
