package wsa.llwvm.util.packet;

import java.io.IOException;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Legacy raw-packet marker kept for gg-internal compatibility.
 *
 * <p>In 1.8.9 these classes implemented {@code Packet} directly and carried an
 * explicit (ViaVersion) packet id plus an {@code EnumConnectionState}. In
 * 1.21.11 packets are typed records/classes registered in
 * {@code GamePacketTypes}, so a free-form id can no longer be sent. The
 * concrete impls now extend the corresponding vanilla serverbound packets and
 * merely retain the id/hand/parameter they were constructed with.
 */
public interface RawPacket {
   int getPacketId();

   /** All legacy impls were client-to-server (PLAY) packets. */
   default boolean isServerbound() {
      return true;
   }

   @Deprecated
   default void readPacketData(FriendlyByteBuf buf) throws IOException {
      throw new UnsupportedOperationException();
   }

   @Deprecated
   default void writePacketData(FriendlyByteBuf buf) throws IOException {
      throw new UnsupportedOperationException();
   }
}
