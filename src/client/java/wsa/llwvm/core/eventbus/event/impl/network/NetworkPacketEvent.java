package wsa.llwvm.core.eventbus.event.impl.network;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.network.protocol.Packet;

public final class NetworkPacketEvent extends AbstractCancellableEvent {
   private Packet<?> packet;
   private final NetworkPacketEvent.Type type;

   public NetworkPacketEvent(Packet<?> packet, NetworkPacketEvent.Type type) {
      this.packet = packet;
      this.type = type;
   }

   public <T extends Packet<?>> T getPacket() {
      return (T)this.packet;
   }

   public void setPacket(Packet<?> packet) {
      this.packet = packet;
   }

   public NetworkPacketEvent.Type getType() {
      return this.type;
   }

   public enum Type {
      RECEIVING,
      SENDING;
   }
}
