package wsa.llwvm.core.eventbus.event.impl.game;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.world.level.Level;

public final class GameWorldChangeEvent extends AbstractEvent {
   private final Level world;

   public Level getWorld() {
      return this.world;
   }

   public GameWorldChangeEvent(Level world) {
      this.world = world;
   }
}
