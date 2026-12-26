package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.world.entity.Entity;

public final class RenderEntityOutlineEvent extends AbstractCancellableEvent {
   private final Entity entity;
   private boolean flag;

   public RenderEntityOutlineEvent(Entity entity) {
      this.entity = entity;
      this.flag = false;
   }

   public Entity getEntity() {
      return this.entity;
   }

   public boolean isFlag() {
      return this.flag;
   }

   public void setFlag(boolean flag) {
      this.flag = flag;
   }
}
