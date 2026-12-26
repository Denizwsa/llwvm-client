package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import wsa.llwvm.util.player.MovementUtil;

public final class PlayerPreStrafeEvent extends AbstractEvent {
   private float forward;
   private float strafe;
   private float friction;
   private float yaw;

   public PlayerPreStrafeEvent(float forward, float strafe, float friction, float yaw) {
      this.forward = forward;
      this.strafe = strafe;
      this.friction = friction;
      this.yaw = yaw;
   }

   public void setSpeed(double speed) {
      this.friction = (float)speed;
      if (this.forward != 0.0F && this.strafe != 0.0F) {
         this.friction *= 0.98F;
      }

      MovementUtil.strafe(0.0);
   }

   public float getForward() {
      return this.forward;
   }

   public float getStrafe() {
      return this.strafe;
   }

   public float getFriction() {
      return this.friction;
   }

   public float getYaw() {
      return this.yaw;
   }

   public void setForward(float forward) {
      this.forward = forward;
   }

   public void setStrafe(float strafe) {
      this.strafe = strafe;
   }

   public void setFriction(float friction) {
      this.friction = friction;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }
}
