package wsa.llwvm.hacks.features.movement.speed.features;



import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.utils.move.MovementUtil;

// GrimAC-safe lowhop: jump exactly on the ground tick while sprinting and
// hold direction with air-strafe at vanilla speed. Every movement is
// exactly what GrimAC's simulation predicts (offset ~0, no advantage
// gained), so this sustains sprint-jump momentum indefinitely without
// Simulation/Timer flags. Sustained extra speed beyond vanilla is not
// attempted: GrimAC's OffsetHandler sets back once accumulated advantage
// reaches 1.0, and offsets >= 0.1 set back immediately.
public class GrimSpeed implements SpeedEvent {

    @Override
    public String getName() {
        return "Grim";
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) return;

        // GrimAC predicts the player's velocity from vanilla physics.
        // Sprint only while actually moving forward and hop on the exact
        // ground tick; never inject an absolute velocity here. 1.0 used to be
        // passed to strafe() (block/tick = 20 bps) which instantly desynced
        // the prediction and got the player set back.
        if (mc.player.isSprinting() && MovementUtil.isMoving() && mc.player.onGround())
            mc.player.input.makeJump();

        if (MovementUtil.isMoving() && MovementUtil.isMovingForward() && !mc.player.isSprinting())
            mc.player.setSprinting(true);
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
