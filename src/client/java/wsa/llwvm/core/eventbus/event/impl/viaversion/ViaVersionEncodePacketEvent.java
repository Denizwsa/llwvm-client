package wsa.llwvm.core.eventbus.event.impl.viaversion;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import io.netty.buffer.ByteBuf;

public final class ViaVersionEncodePacketEvent extends AbstractCancellableEvent {
   private final ByteBuf byteBuf;
   private final int id;

   public ViaVersionEncodePacketEvent(ByteBuf byteBuf, int id) {
      this.byteBuf = byteBuf;
      this.id = id;
   }

   public ByteBuf getByteBuf() {
      return this.byteBuf;
   }

   public int getId() {
      return this.id;
   }
}
