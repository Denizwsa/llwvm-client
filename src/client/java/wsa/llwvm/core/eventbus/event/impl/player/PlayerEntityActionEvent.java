package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;

public final class PlayerEntityActionEvent extends AbstractCancellableEvent {
   private final PlayerEntityActionEvent.Action action;
   private boolean flag;

   public PlayerEntityActionEvent(PlayerEntityActionEvent.Action action, boolean flag) {
      this.action = action;
      this.flag = flag;
   }

   public PlayerEntityActionEvent.Action getAction() {
      return this.action;
   }

   public boolean isFlag() {
      return this.flag;
   }

   public void setFlag(boolean flag) {
      this.flag = flag;
   }

   public enum Action {
      JUMP,
      SNEAK,
      SPRINT;
   }
}
