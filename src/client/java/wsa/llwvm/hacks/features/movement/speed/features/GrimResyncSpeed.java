package wsa.llwvm.hacks.features.movement.speed.features;

import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.dev.GrimFly;
import wsa.llwvm.hacks.features.dev.GrimSpeedModule;
import wsa.llwvm.hacks.features.movement.GrimResyncEngine;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;

public class GrimResyncSpeed implements SpeedEvent {
    @Override
    public String getName() {
        return "Grim Resync";
    }

    public void activate() {
        if (mc.player == null) return;
        pushConfig();
    }

    private static void pushConfig() {
        if (ModuleManager.getModuleState(FlyModule.class) || ModuleManager.getModuleState(GrimFly.class)) {
            GrimResyncEngine.clearConfig(GrimResyncEngine.Source.SPEED);
            return;
        }
        GrimResyncEngine.updateConfig(
                GrimResyncEngine.Source.SPEED,
                GrimSpeedModule.grimResyncSpeed.get(),
                GrimSpeedModule.grimResyncHover.get(),
                GrimSpeedModule.grimResyncAutoJump.get(),
                false,
                () -> {
                    GrimSpeedModule module = ModuleManager.getModule(GrimSpeedModule.class);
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
        if (mc.player == null) return;
        pushConfig();
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
    }
}
