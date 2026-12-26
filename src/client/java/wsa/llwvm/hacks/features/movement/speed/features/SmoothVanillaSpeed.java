package wsa.llwvm.hacks.features.movement.speed.features;



import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.utils.move.MovementUtil;

public class SmoothVanillaSpeed implements SpeedEvent {

    @Override
    public String getName() {
        return "Smooth Vanilla";
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) return;

        if (!mc.player.onGround())
            MovementUtil.smoothStrafe(SpeedModule.vanillaSpeed.get());
    }

    @Override
    public void onMotion(MotionEvent event) {
    }

    @Override
    public void onTick(TickEvent event) {
    }

    @Override
    public void onMove(MoveEvent event) {
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
    }
}