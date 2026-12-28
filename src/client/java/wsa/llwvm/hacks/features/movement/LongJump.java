package wsa.llwvm.hacks.features.movement;

import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.SendPacketEvent;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.math.TimerUtil;
import wsa.llwvm.utils.move.MovementUtil;
import wsa.llwvm.utils.packet.PacketUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import wsa.llwvm.utils.input.Keys;

public class LongJump extends Module {

    @Setting
    private final ListValue longJumpMode = new ListValue(
            "Long Jump Mode",
            new String[]{"Matrix", "Grim", "OldGrim"},
            "Matrix"
    );

    @Setting
    public static final BooleanValue airViewBobbing = new BooleanValue("Air View Bobbing", false);

    @Setting
    private final FloatValue grimBoost = new FloatValue("Grim Boost", 0.06f, 0.0f, 0.12f, "",
            () -> longJumpMode.get().equalsIgnoreCase("grim"));

    private boolean start;
    private boolean matrix2Started;
    private boolean matrix2Airborne;
    private int grimTicks;
    private double grimAdvantage;
    private int oldGrimTicks;

    public LongJump() {
        super("Long Jump", ModuleCategory.Movement, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String tag() {
        return longJumpMode.get();
    }

    @Override
    public void onEnable() {
        if (longJumpMode.get().equalsIgnoreCase("grim")) {
            grimTicks = 0;
            grimAdvantage = 0.0;
        }

        if (longJumpMode.get().equalsIgnoreCase("oldgrim")) {
            oldGrimTicks = 0;

            if (mc.player != null && MovementUtil.fallTicks >= 2) {
                for (int i = 0; i < 20; i++)
                    PacketUtil.sendPacketAsSilent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
            }
        }
    }

    @Override
    public void onDisable() {
        matrix2Started = false;
        matrix2Airborne = false;
        start = false;
        grimTicks = 0;
        grimAdvantage = 0.0;
        oldGrimTicks = 0;
        TimerUtil.reset();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) {
            matrix2Started = false;
            matrix2Airborne = false;
            start = false;
            grimTicks = 0;
            return;
        }

        switch (longJumpMode.get().toLowerCase()) {
            case "grim": {
                // Offset-budget longjump (GrimAC OffsetHandler math):
                // raising horizontal velocity by a few percent per airborne
                // tick keeps each tick's prediction offset far below the
                // 0.1 immediate-setback threshold, and the estimated
                // accumulated advantage stays below the 1.0 setback ceiling
                // for the duration of one jump. No packet spam, no timer.
                grimTicks++;
                var player = mc.player;
                if (player.onGround()) {
                    grimAdvantage = 0.0;
                    if (player.isSprinting() && MovementUtil.isMoving())
                        player.input.makeJump();
                } else {
                    Vec3 vel = player.getDeltaMovement();
                    double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
                    double boost = grimBoost.get();
                    double extra = horiz * boost;
                    if (extra > 0.0 && extra <= 0.07 && grimAdvantage + extra <= 0.85) {
                        player.setDeltaMovement(vel.x * (1.0 + boost), vel.y, vel.z * (1.0 + boost));
                        grimAdvantage += extra;
                    }
                }
                break;
            }

            case "oldgrim":
                oldGrimTicks++;

                if (mc.player.onGround())
                    mc.player.input.makeJump();

                int oldAirTicks = MovementUtil.fallTicks;
                if (oldAirTicks == 1) {
                    PacketUtil.sendPacketAsSilent(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
                    PacketUtil.sendPacketAsSilent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
                } else if (oldAirTicks == 2) {
                    for (int i = 0; i < 10; i++)
                        PacketUtil.sendPacketAsSilent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
                } else if (oldGrimTicks == 2) {
                    for (int i = 0; i < 4; i++)
                        PacketUtil.sendPacketAsSilent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
                }
                break;

            case "matrix":
                if (!mc.player.isSprinting()) {
                    matrix2Started = false;
                    matrix2Airborne = false;
                    start = false;
                    return;
                }

                if (!start) {
                    matrix2Started = false;
                    matrix2Airborne = false;
                    start = true;
                    return;
                }

                if (matrix2Airborne && mc.player.onGround()) {
                    setState(false);
                    return;
                }

                if (mc.player.onGround())
                    mc.player.input.makeJump();

                matrix2Started = true;

                if (mc.player.tickCount > 1)
                    MovementUtil.setVelocityY(mc.player.getDeltaMovement().y + 0.00348);

                if (matrix2Started && mc.player.fallDistance > 0.1F) {
                    MovementUtil.setVelocityY(0.42);
                    MovementUtil.strafe(1.97F);
                }

                matrix2Airborne = !mc.player.onGround();
                break;
        }
    }

    @Override
    public void onMotion(MotionEvent event) {
        switch (longJumpMode.get().toLowerCase()) {
            case "oldgrim":
                event.pitch += (float) (Math.random() * 0.5);

                int oldAirTicks = MovementUtil.fallTicks;
                if (oldGrimTicks > 4)
                    TimerUtil.timerSpeed = 1.0F;
                else if (oldGrimTicks > 2)
                    TimerUtil.timerSpeed = 1.0F;
                else if (oldAirTicks == 1)
                    TimerUtil.timerSpeed = 0.8F;
                else if (oldAirTicks > 2)
                    TimerUtil.timerSpeed = 2.0F;
                break;

            case "matrix":
                if (matrix2Started && mc.player != null && mc.player.fallDistance > 0.1F)
                    event.isMoving = true;
                break;
        }
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
        if (mc.player == null) return;

        Packet<?> packet = event.packet;

        if (longJumpMode.get().equalsIgnoreCase("oldgrim") && packet instanceof ServerboundMovePlayerPacket && oldGrimTicks >= 2 && MovementUtil.fallTicks >= 1)
            event.cancel();
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (mc.player == null) return;

        Packet<?> packet = event.packet;

        switch (longJumpMode.get().toLowerCase()) {
            case "grim":
            case "oldgrim":
                if (packet instanceof ClientboundSetEntityMotionPacket(int id1, Vec3 movement) && id1 == mc.player.getId()) {
                    if (movement.y / 8000.0 < 0.0)
                        setState(false);
                }
                break;

            case "matrix":
                if (!(packet instanceof ClientboundPlayerPositionPacket(
                        int id, PositionMoveRotation change, java.util.Set<net.minecraft.world.entity.Relative> relatives
                )))
                    return;

                event.cancel();

                PositionMoveRotation absolute = PositionMoveRotation.calculateAbsolute(
                        PositionMoveRotation.of(mc.player),
                        change,
                        relatives
                );
                Vec3 position = absolute.position();

                // Since 26.3 the teleport acknowledgement carries the confirmed position itself.
                PacketUtil.sendPacketAsSilent(new ServerboundAcceptTeleportationPacket(
                        id,
                        position.x,
                        position.y,
                        position.z,
                        mc.player.getYRot(),
                        mc.player.getXRot()
                ));

                mc.player.setPos(position);
                mc.player.jumpFromGround();
                setState(false);
                break;
        }
    }
}
