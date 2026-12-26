package wsa.llwvm.core.eventbus.event.impl.entity;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class EntityCollisionBorderSizeEvent extends AbstractEvent {
   private float borderSize;

   public EntityCollisionBorderSizeEvent(float borderSize) {
      this.borderSize = borderSize;
   }

   public float getBorderSize() {
      return this.borderSize;
   }

   public void setBorderSize(float borderSize) {
      this.borderSize = borderSize;
   }
}
