package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.world.item.ItemStack;

public final class RenderItemEvent extends AbstractEvent {
   private final ItemStack itemStack;
   private boolean blocking;

   public RenderItemEvent(ItemStack itemStack) {
      this.itemStack = itemStack;
   }

   public ItemStack getItemStack() {
      return this.itemStack;
   }

   public boolean isBlocking() {
      return this.blocking;
   }

   public void setBlocking(boolean blocking) {
      this.blocking = blocking;
   }
}
