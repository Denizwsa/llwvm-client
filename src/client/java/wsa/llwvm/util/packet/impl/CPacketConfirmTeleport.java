package wsa.llwvm.util.packet.impl;

import wsa.llwvm.util.packet.RawPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;

/**
 * Legacy teleport confirmation wrapper. 26.4's accept-teleportation packet is
 * a final record carrying the acknowledged position/rotation as well, so this
 * class keeps the legacy id and builds the packet on demand.
 */
public class CPacketConfirmTeleport implements RawPacket {
   private final int teleportID;

   public CPacketConfirmTeleport(int teleportID) {
      this.teleportID = teleportID;
   }

   public ServerboundAcceptTeleportationPacket packet() {
      var player = Minecraft.getInstance().player;
      return new ServerboundAcceptTeleportationPacket(
         this.teleportID,
         player != null ? player.getX() : 0.0,
         player != null ? player.getY() : 0.0,
         player != null ? player.getZ() : 0.0,
         player != null ? player.getYRot() : 0.0F,
         player != null ? player.getXRot() : 0.0F);
   }

   @Override
   public int getPacketId() {
      return 0;
   }

   public int getTeleportID() {
      return this.teleportID;
   }
}
