package wsa.llwvm.util.rotation;

import java.util.Random;
import net.minecraft.util.Mth;

/** Pure-math rotation models, OpenAdjust-style. */
public enum RotationModel {
   INSTANT,
   LINEAR,
   STEP,
   DISTRIBUTED,
   ORGANIC,
   RANDOMIZED_LINEAR;

   public Rotation apply(float currentYaw, float currentPitch, float targetYaw, float targetPitch,
                         float speed, float maxAngle, float stepAngle, float driftIntensity, float jitterIntensity, long seed) {
      float dyaw = Mth.wrapDegrees(targetYaw - currentYaw);
      float dpitch = Mth.wrapDegrees(targetPitch - currentPitch);
      float max = maxAngle <= 0.0F ? Float.MAX_VALUE : maxAngle;
      dyaw = Math.clamp(dyaw, -max, max);
      dpitch = Math.clamp(dpitch, -max, max);

      float yaw;
      float pitch;
      switch (this) {
         case INSTANT -> {
            yaw = currentYaw + dyaw; pitch = currentPitch + dpitch;
         }
         case STEP -> {
            float step = stepAngle <= 0.0F ? 10.0F : stepAngle;
            yaw = currentYaw + snap(dyaw, step);
            pitch = currentPitch + snap(dpitch, step);
         }
         case DISTRIBUTED -> {
            yaw = currentYaw + dyaw * 0.45F;
            pitch = currentPitch + dpitch * 0.45F;
         }
         case ORGANIC -> {
            float t = Math.clamp(speed, 0.0F, 1.0F);
            float ease = t * t * (3.0F - 2.0F * t);
            yaw = currentYaw + dyaw * ease;
            pitch = currentPitch + dpitch * ease;
         }
         case RANDOMIZED_LINEAR -> {
            Random rand = new Random(seed);
            float amount = Math.clamp(speed + (rand.nextFloat() - 0.5F) * jitterIntensity, 0.0F, 1.0F);
            yaw = currentYaw + dyaw * amount;
            pitch = currentPitch + dpitch * amount;
         }
         default -> { // LINEAR
            yaw = currentYaw + Math.clamp(dyaw, -speed, speed);
            pitch = currentPitch + Math.clamp(dpitch, -speed, speed);
         }
      }

      Random rand = new Random(seed);
      yaw += (rand.nextFloat() - 0.5F) * driftIntensity;
      pitch += (rand.nextFloat() - 0.5F) * driftIntensity * 0.5F;
      if (this != RANDOMIZED_LINEAR) {
         rand = new Random(seed ^ 0x5DEECE66DL);
         yaw += (rand.nextFloat() - 0.5F) * jitterIntensity;
         pitch += (rand.nextFloat() - 0.5F) * jitterIntensity;
      }

      return new Rotation(yaw, Math.clamp(pitch, -90.0F, 90.0F));
   }

   private static float snap(float value, float step) {
      if (value == 0.0F) return 0.0F;
      return Math.signum(value) * Math.min(Math.abs(value), Math.round(Math.abs(value) / step) * step);
   }
}
