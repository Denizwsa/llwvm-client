package wsa.llwvm.hacks.features.movement.speed.features;



import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.utils.math.TimerUtil;
import wsa.llwvm.utils.move.MovementUtil;

// Timer-balance burst speed (~10 bps) for GrimAC.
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
public class BurstSpeed implements SpeedEvent {

    private static double debtMs;
    private static long lastMoveMs;
    private static boolean bursting = true;

    @Override
    public String getName() {
        return "Burst";
    }

    public static void reset() {
        debtMs = 0.0;
        lastMoveMs = 0L;
        bursting = true;
        TimerUtil.reset();
    }

    private static int estimatedPing() {
        if (mc.getConnection() == null) return 50;
        var info = mc.getConnection().getPlayerInfo(mc.getUser().getProfileId());
        return info != null ? info.getLatency() : 50;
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

        if (!MovementUtil.isMoving() || !mc.player.isSprinting()) {
            bursting = false;
            TimerUtil.timerSpeed = 1.0F;
            return;
        }

        // Vanilla sprint-jump covers ~5.7 blocks/second at timer 1.0.
        // GrimAC's Timer balance can run ahead of the player clock by up to
        // its drift (120ms) plus roughly half the ping before packets get
        // cancelled, so scale the working budget with measured latency.
        double budget = Math.clamp(100.0 + estimatedPing() / 2.0, 120.0, 300.0);
        float target = Math.clamp(SpeedModule.burstBps.get() / 5.7f, 1.0f, 3.0f);
        double costPerTick = (target - 1.0) * 50.0;

        if (bursting) {
            if (debtMs + costPerTick > budget) {
                bursting = false;
            } else {
                TimerUtil.timerSpeed = target;
                debtMs += costPerTick;
                return;
            }
        }

        // Recovery phase: run slightly slow so the balance debt drains
        // while still moving, then burst again.
        TimerUtil.timerSpeed = 0.9F;
        debtMs = Math.max(0.0, debtMs - (50.0 / 0.9 - 50.0));
        if (debtMs <= budget * 0.25)
            bursting = true;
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
