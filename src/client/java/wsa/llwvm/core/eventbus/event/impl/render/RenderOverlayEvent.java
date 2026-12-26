package wsa.llwvm.core.eventbus.event.impl.render;

import com.mojang.blaze3d.platform.Window;
import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class RenderOverlayEvent extends AbstractEvent {
   private final Window window;
   private final float partialTicks;

   public RenderOverlayEvent(Window window, float partialTicks) {
      this.window = window;
      this.partialTicks = partialTicks;
   }

   public Window getWindow() {
      return this.window;
   }

   /** 1.21 replacement for the old ScaledResolution accessor. */
   public Window getScaledResolution() {
      return this.window;
   }

   public float getPartialTicks() {
      return this.partialTicks;
   }
}
