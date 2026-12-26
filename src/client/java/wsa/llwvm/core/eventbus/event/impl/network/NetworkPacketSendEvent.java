package wsa.llwvm.core.eventbus.event.impl.network;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.network.protocol.Packet;

public final class NetworkPacketSendEvent extends AbstractCancellableEvent {
   private Packet<?> packet;

   public NetworkPacketSendEvent(Packet<?> packet) {
      this.packet = packet;
   }

   public <T extends Packet<?>> T getPacket() {
      return (T)this.packet;
   }

   public void setPacket(Packet<?> packet) {
      this.packet = packet;
   }
}
