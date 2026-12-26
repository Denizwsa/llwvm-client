package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.client.gui.screens.Screen;

public final class RenderGuiDrawScreenEvent extends AbstractEvent {
   private final Screen screen;
   private final int mouseX;
   private final int mouseY;
   private final float partialTicks;

   public RenderGuiDrawScreenEvent(Screen screen, int mouseX, int mouseY, float partialTicks) {
      this.screen = screen;
      this.mouseX = mouseX;
      this.mouseY = mouseY;
      this.partialTicks = partialTicks;
   }

   public Screen getScreen() {
      return this.screen;
   }

   public int getMouseX() {
      return this.mouseX;
   }

   public int getMouseY() {
      return this.mouseY;
   }

   public float getPartialTicks() {
      return this.partialTicks;
   }
}
