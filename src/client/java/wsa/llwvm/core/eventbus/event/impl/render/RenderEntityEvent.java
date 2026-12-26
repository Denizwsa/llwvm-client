package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.world.entity.Entity;

public final class RenderEntityEvent extends AbstractCancellableEvent {
   private final RenderEntityEvent.State state;
   private final Entity entity;

   public RenderEntityEvent(RenderEntityEvent.State state, Entity entity) {
      this.state = state;
      this.entity = entity;
   }

   public RenderEntityEvent.State getState() {
      return this.state;
   }

   public Entity getEntity() {
      return this.entity;
   }

   public enum State {
      PRE,
      POST;
   }
}
