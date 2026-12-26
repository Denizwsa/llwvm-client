package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class PlayerSlowDownEvent extends AbstractEvent {
   private float moveForwardMultiplier;
   private float moveStrafingMultiplier;

   public PlayerSlowDownEvent(float moveForwardMultiplier, float moveStrafingMultiplier) {
      this.moveForwardMultiplier = moveForwardMultiplier;
      this.moveStrafingMultiplier = moveStrafingMultiplier;
   }

   public float getMoveForwardMultiplier() {
      return this.moveForwardMultiplier;
   }

   public float getMoveStrafingMultiplier() {
      return this.moveStrafingMultiplier;
   }

   public void setMoveStrafingMultiplier(float moveStrafingMultiplier) {
      this.moveStrafingMultiplier = moveStrafingMultiplier;
   }

   public void setMoveForwardMultiplier(float moveForwardMultiplier) {
      this.moveForwardMultiplier = moveForwardMultiplier;
   }
}
