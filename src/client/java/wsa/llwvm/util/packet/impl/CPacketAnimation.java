package wsa.llwvm.util.packet.impl;

import wsa.llwvm.util.packet.RawPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;

/**
 * Legacy swing-packet wrapper. 26.4 has no per-hand swing packet: the only
 * swing is the singleton {@link ServerboundPunchPacket#INSTANCE}, so this
 * class keeps the legacy packet id/hand parameters and exposes that packet.
 */
public class CPacketAnimation implements RawPacket {
   private final int packetId;
   private final int hand;

   public CPacketAnimation(int packetId, int hand) {
      this.packetId = packetId;
      this.hand = hand;
   }

   public ServerboundPunchPacket packet() {
      return ServerboundPunchPacket.INSTANCE;
   }

   @Override
   public int getPacketId() {
      return this.packetId;
   }
}
