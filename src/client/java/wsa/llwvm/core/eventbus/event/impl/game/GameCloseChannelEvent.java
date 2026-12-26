package wsa.llwvm.core.eventbus.event.impl.game;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.network.chat.Component;

public final class GameCloseChannelEvent extends AbstractEvent {
   private final Component message;

   public Component getMessage() {
      return this.message;
   }

   public GameCloseChannelEvent(Component message) {
      this.message = message;
   }
}
