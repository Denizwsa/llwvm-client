package wsa.llwvm.game.wrapper;

import net.minecraft.client.Minecraft;

/**
 * gg-internal snapshot of the gui-scaled size, replacing the removed vanilla
 * {@code net.minecraft.client.gui.ScaledResolution} (1.8.9). Values are taken from
 * {@link Minecraft#getWindow()} ({@code getGuiScaledWidth/Height} and {@code getGuiScale}).
 */
public final class ScaledResolution {
   private final int scaledWidth;
   private final int scaledHeight;
   private final int scaleFactor;

   public ScaledResolution(Minecraft minecraft) {
      this.scaledWidth = minecraft.getWindow().getGuiScaledWidth();
      this.scaledHeight = minecraft.getWindow().getGuiScaledHeight();
      this.scaleFactor = minecraft.getWindow().getGuiScale();
   }

   public ScaledResolution(int scaledWidth, int scaledHeight, int scaleFactor) {
      this.scaledWidth = scaledWidth;
      this.scaledHeight = scaledHeight;
      this.scaleFactor = scaleFactor;
   }

   public int getScaledWidth() {
      return this.scaledWidth;
   }

   public double getScaledWidth_double() {
      return this.scaledWidth;
   }

   public int getScaledHeight() {
      return this.scaledHeight;
   }

   public double getScaledHeight_double() {
      return this.scaledHeight;
   }

   public int getScaleFactor() {
      return this.scaleFactor;
   }
}
