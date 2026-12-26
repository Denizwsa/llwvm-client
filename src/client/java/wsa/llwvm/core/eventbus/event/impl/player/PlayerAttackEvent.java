package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.world.entity.Entity;

public final class PlayerAttackEvent extends AbstractEvent {
   private final Entity target;
   private boolean slowDown;
   private boolean resetSprint;

   public PlayerAttackEvent(Entity target) {
      this.target = target;
      this.slowDown = true;
      this.resetSprint = true;
   }

   public Entity getTarget() {
      return this.target;
   }

   public boolean isSlowDown() {
      return this.slowDown;
   }

   public boolean isResetSprint() {
      return this.resetSprint;
   }

   public void setSlowDown(boolean slowDown) {
      this.slowDown = slowDown;
   }

   public void setResetSprint(boolean resetSprint) {
      this.resetSprint = resetSprint;
   }
}
