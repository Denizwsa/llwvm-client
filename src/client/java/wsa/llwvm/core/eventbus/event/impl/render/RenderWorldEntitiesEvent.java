package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class RenderWorldEntitiesEvent extends AbstractEvent {
   private final float partialTicks;

   public RenderWorldEntitiesEvent(float partialTicks) {
      this.partialTicks = partialTicks;
   }

   public float getPartialTicks() {
      return this.partialTicks;
   }
}
