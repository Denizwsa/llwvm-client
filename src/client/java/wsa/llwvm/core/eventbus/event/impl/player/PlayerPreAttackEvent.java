package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.world.entity.LivingEntity;

public final class PlayerPreAttackEvent extends AbstractCancellableEvent {
   private final LivingEntity target;
   private final boolean attack;
   private final boolean swing;
   private boolean cancelAttack;
   private boolean cancelSwing;

   public PlayerPreAttackEvent() {
      this(null, true, false);
   }

   public PlayerPreAttackEvent(LivingEntity target) {
      this(target, true, false);
   }

   public PlayerPreAttackEvent(LivingEntity target, boolean attack, boolean swing) {
      this.target = target;
      this.attack = attack;
      this.swing = swing;
   }

   public LivingEntity getTarget() {
      return this.target;
   }

   public boolean isAttack() {
      return this.attack;
   }

   public boolean isSwing() {
      return this.swing;
   }

   public boolean isCancelAttack() {
      return this.cancelAttack || isCancelled();
   }

   public boolean isCancelSwing() {
      return this.cancelSwing || isCancelled();
   }

   public void setCancelAttack(boolean cancelAttack) {
      this.cancelAttack = cancelAttack;
   }

   public void setCancelSwing(boolean cancelSwing) {
      this.cancelSwing = cancelSwing;
   }
}
