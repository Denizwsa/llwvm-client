package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;

public final class RenderScoreboardEvent extends AbstractCancellableEvent {
   private final float x;
   private final float y;
   private final float width;
   private final float height;
   private float drawX;
   private float drawY;
   private float scale = 1.0F;
   private boolean removeBackground;
   private boolean removeScore;
   private boolean fontShadow;

   public RenderScoreboardEvent(float x, float y, float width, float height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      this.drawX = x;
      this.drawY = y;
   }

   public void setDrawX(float drawX) {
      this.drawX = drawX;
   }

   public void setDrawY(float drawY) {
      this.drawY = drawY;
   }

   public void setScale(float scale) {
      this.scale = scale;
   }

   public void setRemoveBackground(boolean removeBackground) {
      this.removeBackground = removeBackground;
   }

   public void setRemoveScore(boolean removeScore) {
      this.removeScore = removeScore;
   }

   public void setFontShadow(boolean fontShadow) {
      this.fontShadow = fontShadow;
   }

   public float getX() {
      return this.x;
   }

   public float getY() {
      return this.y;
   }

   public float getWidth() {
      return this.width;
   }

   public float getHeight() {
      return this.height;
   }

   public float getDrawX() {
      return this.drawX;
   }

   public float getDrawY() {
      return this.drawY;
   }

   public float getScale() {
      return this.scale;
   }

   public boolean isRemoveBackground() {
      return this.removeBackground;
   }

   public boolean isRemoveScore() {
      return this.removeScore;
   }

   public boolean isFontShadow() {
      return this.fontShadow;
   }
}
