package wsa.llwvm.hacks.features.movement.speed.features;

import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.utils.move.MovementUtil;

public class VulcanSpeed implements SpeedEvent {

    @Override
    public String getName() {
        return "Vulcan";
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) return;

        if (!MovementUtil.isMoving()) {
            return;
        }

        if (mc.player.onGround()) {
            MovementUtil.strafe(MovementUtil.getSpeed());
            mc.player.input.makeJump();
            return;
        }

        switch (MovementUtil.fallTicks) {
            case 2, 9:
                MovementUtil.strafe(MovementUtil.getSpeed());
                break;
        }
    }

    @Override
    public void onMotion(MotionEvent event) {
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player != null && MovementUtil.isMoving())
            mc.options.keyJump.setDown(false);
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
