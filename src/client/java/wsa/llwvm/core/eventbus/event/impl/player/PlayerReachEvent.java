package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class PlayerReachEvent extends AbstractEvent {
   private double reach;

   public PlayerReachEvent(double reach) {
      this.reach = reach;
   }

   public double getReach() {
      return this.reach;
   }

   public void setReach(double reach) {
      this.reach = reach;
   }
}
