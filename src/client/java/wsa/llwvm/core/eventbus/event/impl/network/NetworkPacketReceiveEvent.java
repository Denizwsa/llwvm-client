package wsa.llwvm.core.eventbus.event.impl.network;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.network.protocol.Packet;

public final class NetworkPacketReceiveEvent extends AbstractCancellableEvent {
   private Packet<?> packet;

   public NetworkPacketReceiveEvent(Packet<?> packet) {
      this.packet = packet;
   }

   public <T extends Packet<?>> T getPacket() {
      return (T)this.packet;
   }

   public void setPacket(Packet<?> packet) {
      this.packet = packet;
   }
}
