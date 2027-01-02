package wsa.llwvm.utils.packet;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Tracks the position of a target entity from vanilla movement packets, even while
 * those packets are still sitting in a queue and have not been applied to the
 * client-side entity yet.
 */
public final class TrackedEntityPosition {
    private final VecDeltaCodec codec = new VecDeltaCodec();

    public TrackedEntityPosition() {
        codec.setBase(Vec3.ZERO);
    }

    public TrackedEntityPosition(Vec3 initialPosition) {
        codec.setBase(initialPosition != null ? initialPosition : Vec3.ZERO);
    }

    public Vec3 base() {
        return codec.getBase();
    }

    public void setBase(Vec3 position) {
        codec.setBase(position != null ? position : Vec3.ZERO);
    }

    public void setBaseFrom(Entity entity) {
        Vec3 serverPosition = entity.getPositionCodec().getBase();
        codec.setBase(serverPosition != null ? serverPosition : entity.position());
    }

    /**
     * Applies the movement information of a packet to the tracked position.
     *
     * @return the tracked position after the packet, or {@code null} when the
     * packet does not move the target.
     */
    public Vec3 handlePacket(Packet<?> packet, ClientLevel level, Entity target) {
        if (packet == null || level == null || target == null)
            return null;

        Vec3 trackedPosition;
        if (packet instanceof ClientboundMoveEntityPacket movePacket) {
            if (!movePacket.hasPosition() || movePacket.getEntity(level) != target)
                return null;
            trackedPosition = movePacket.getPositionDelta().decode(codec).endPosition();
        } else if (packet instanceof ClientboundTeleportEntityPacket teleportPacket) {
            if (teleportPacket.id() != target.getId())
                return null;
            trackedPosition = teleportPacket.change().position();
        } else if (packet instanceof ClientboundEntityPositionSyncPacket positionSyncPacket) {
            if (positionSyncPacket.id() != target.getId())
                return null;
            trackedPosition = positionSyncPacket.position().endPosition();
        } else {
            return null;
        }

        codec.setBase(trackedPosition);
        return trackedPosition;
    }
}
