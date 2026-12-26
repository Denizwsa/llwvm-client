package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.world.entity.Entity;

public final class RenderEntityNameEvent extends AbstractCancellableEvent {
   private final Entity entity;

   public RenderEntityNameEvent(Entity entity) {
      this.entity = entity;
   }

   public Entity getEntity() {
      return this.entity;
   }
}
