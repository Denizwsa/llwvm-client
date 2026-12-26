package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class PlayerToolDigEfficiencyEvent extends AbstractEvent {
   private float hardness;

   public PlayerToolDigEfficiencyEvent(float hardness) {
      this.hardness = hardness;
   }

   public float getHardness() {
      return this.hardness;
   }

   public void setHardness(float hardness) {
      this.hardness = hardness;
   }
}
