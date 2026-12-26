package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;

public final class PlayerPreNetworkUpdateEvent extends AbstractCancellableEvent {
   private double x;
   private double y;
   private double z;
   private float yaw;
   private float pitch;
   private boolean onGround;
   private boolean sprinting;
   private boolean sneaking;
   private boolean isForcePositionPacket;

   public PlayerPreNetworkUpdateEvent(double x, double y, double z, float yaw, float pitch, boolean onGround, boolean sprinting, boolean sneaking) {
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

   public boolean isForcePositionPacket() {
      return this.isForcePositionPacket;
   }

   public void setX(double x) {
      this.x = x;
   }

   public void setY(double y) {
      this.y = y;
   }

   public void setZ(double z) {
      this.z = z;
   }

   public void setPitch(float pitch) {
      this.pitch = pitch;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public void setOnGround(boolean onGround) {
      this.onGround = onGround;
   }

   public void setSprinting(boolean sprinting) {
      this.sprinting = sprinting;
   }

   public void setSneaking(boolean sneaking) {
      this.sneaking = sneaking;
   }

   public void setForcePositionPacket(boolean forcePositionPacket) {
      this.isForcePositionPacket = forcePositionPacket;
   }
}
