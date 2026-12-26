package wsa.llwvm.core.eventbus.event.impl.render;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

/** Fired from the first-person item renderer so an animation mode can replace
 *  the whole hand transform. {@code blocking} is true for the sword block pose,
 *  false for the regular swing/idle pose. */
public final class RenderTransformItemBlockEvent extends AbstractEvent {
   private final com.mojang.blaze3d.vertex.PoseStack pose;
   private final float equippedProgress;
   private final float swingProgress;
   private final boolean blocking;

   public RenderTransformItemBlockEvent(float equippedProgress, float swingProgress) {
      this(null, equippedProgress, swingProgress, true);
   }

   public RenderTransformItemBlockEvent(float equippedProgress, float swingProgress, boolean blocking) {
      this(null, equippedProgress, swingProgress, blocking);
   }

   public RenderTransformItemBlockEvent(com.mojang.blaze3d.vertex.PoseStack pose, float equippedProgress, float swingProgress, boolean blocking) {
      this.pose = pose;
      this.equippedProgress = equippedProgress;
      this.swingProgress = swingProgress;
      this.blocking = blocking;
   }

   public com.mojang.blaze3d.vertex.PoseStack getPose() {
      return this.pose;
   }

   public float getEquippedProgress() {
      return this.equippedProgress;
   }

   public float getSwingProgress() {
      return this.swingProgress;
   }

   public boolean isBlocking() {
      return this.blocking;
   }
}
