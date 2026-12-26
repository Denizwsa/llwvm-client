package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class PlayerPostNetworkUpdateEvent extends AbstractEvent {
   private final double x;
   private final double y;
   private final double z;
   private final float yaw;
   private final float pitch;
   private final boolean onGround;
   private final boolean sprinting;
   private final boolean sneaking;

   public PlayerPostNetworkUpdateEvent(double x, double y, double z, float yaw, float pitch, boolean onGround, boolean sprinting, boolean sneaking) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.yaw = yaw;
      this.pitch = pitch;
      this.onGround = onGround;
      this.sprinting = sprinting;
      this.sneaking = sneaking;
   }

   public double getX() {
      return this.x;
   }

   public double getY() {
      return this.y;
   }

   public double getZ() {
      return this.z;
   }

   public float getYaw() {
      return this.yaw;
   }

   public float getPitch() {
      return this.pitch;
   }

   public boolean isOnGround() {
      return this.onGround;
   }

   public boolean isSprinting() {
      return this.sprinting;
   }

   public boolean isSneaking() {
      return this.sneaking;
   }
}
