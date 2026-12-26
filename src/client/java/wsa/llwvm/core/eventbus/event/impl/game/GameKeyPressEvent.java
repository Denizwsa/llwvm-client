package wsa.llwvm.core.eventbus.event.impl.game;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;

public final class GameKeyPressEvent extends AbstractCancellableEvent {
   private final int key;

   public GameKeyPressEvent(int key) {
      this.key = key;
   }

   public int getKey() {
      return this.key;
   }
}
