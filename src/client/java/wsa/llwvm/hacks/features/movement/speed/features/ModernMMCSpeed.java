package wsa.llwvm.hacks.features.movement.speed.features;

import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.movement.speed.SpeedEvent;
import wsa.llwvm.utils.move.MovementUtil;
import wsa.llwvm.utils.packet.PacketUtil;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;

public class ModernMMCSpeed implements SpeedEvent {

    public static int tick1;
    public static int tick2;

    @Override
    public String getName() {
        return "Modern MMC";
    }

    @Override
    public void onUpdate(UpdateEvent event) {
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (mc.player == null) return;

        if (MovementUtil.isMoving()) {
            if (mc.player.onGround()) {
                mc.player.input.makeJump();
            }
        }
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player != null && mc.player.onGround() && MovementUtil.isMoving())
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