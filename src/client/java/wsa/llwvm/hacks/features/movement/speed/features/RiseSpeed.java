package wsa.llwvm.hacks.features.movement.speed.features;



import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.utils.math.TimerUtil;
import wsa.llwvm.utils.move.MovementUtil;

// Rise-style ~10 bps speed for GrimAC, via its Timer balance allowance.
// Real-time speed comes from tick rate rather than per-tick offset:
// sprint-jump bhop keeps every tick's movement exactly what GrimAC's
// simulation predicts (offset ~0), while TimerUtil raises the tick rate
// so about 10 blocks/second are covered in real time. GrimAC's Timer
// check only flags/cancels once the prepaid balance runs ahead of real
// time (its fall-behind allowance - "clock drift" - defaults to 120ms),
// and the balance refills while standing still as GrimAC's player clock
// keeps advancing without counted movements. The fast timer is therefore
// duty-cycled by a client-side debt estimate kept under that allowance
// instead of being run flat-out into cancellations.
public class RiseSpeed implements SpeedEvent {

    private static double debtMs;
    private static long lastMoveMs;

    @Override
    public String getName() {
        return "Rise";
    }

    public static void reset() {
        debtMs = 0.0;
        lastMoveMs = 0L;
        TimerUtil.reset();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) {
            TimerUtil.timerSpeed = 1.0F;
            return;
        }

        boolean moving = MovementUtil.isMoving() && mc.player.isSprinting();
        long now = System.currentTimeMillis();
        if (!moving) {
            if (lastMoveMs != 0L && now - lastMoveMs > 250L)
                debtMs = 0.0;
            TimerUtil.timerSpeed = 1.0F;
            return;
        }
        lastMoveMs = now;

        if (mc.player.onGround())
            mc.player.input.makeJump();

        MovementUtil.strafe(1.0F);
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null) return;

        // Vanilla sprint-jump covers ~5.7 blocks/second at timer 1.0.
        float target = Math.clamp(SpeedModule.riseBps.get() / 5.7f, 1.0f, 3.0f);
        double costPerTick = (target - 1.0) * 50.0;
        if (MovementUtil.isMoving() && mc.player.isSprinting() && debtMs + costPerTick <= 100.0) {
            TimerUtil.timerSpeed = target;
            debtMs += costPerTick;
        } else {
            TimerUtil.timerSpeed = 1.0F;
        }
    }

    @Override
    public void onMotion(MotionEvent event) {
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
