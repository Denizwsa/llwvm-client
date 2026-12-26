package wsa.llwvm.core.eventbus.event.impl.network;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.network.protocol.Packet;

public final class NetworkPostPacketEvent extends AbstractEvent {
   private final Packet<?> packet;

   public NetworkPostPacketEvent(Packet<?> packet) {
      this.packet = packet;
   }

   public <T extends Packet<?>> T getPacket() {
      return (T)this.packet;
   }
}
