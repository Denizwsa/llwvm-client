package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;

public final class PlayerJumpEvent extends AbstractCancellableEvent {
   private float yaw;

   public PlayerJumpEvent(float yaw) {
      this.yaw = yaw;
   }

   public float getYaw() {
      return this.yaw;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }
}
