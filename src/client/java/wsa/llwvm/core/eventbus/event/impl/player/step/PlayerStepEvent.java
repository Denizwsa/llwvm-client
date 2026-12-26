package wsa.llwvm.core.eventbus.event.impl.player.step;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;

public abstract class PlayerStepEvent extends AbstractCancellableEvent {
   private float stepHeight;

   public PlayerStepEvent(float stepHeight) {
      this.stepHeight = stepHeight;
   }

   public float getStepHeight() {
      return this.stepHeight;
   }

   public void setStepHeight(float stepHeight) {
      this.stepHeight = stepHeight;
   }
}
