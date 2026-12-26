package wsa.llwvm.util.rotation;

import wsa.llwvm.util.player.MovementUtil;
import java.util.Random;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class MovementFixUtil {
   private MovementFixUtil() {
   }

   /** Select the 3x3 movement key combination whose world direction is closest to desiredYaw. */
   public static float[] snapMovement(float forward, float strafe, float desiredYaw, float baseYaw) {
      if (forward == 0.0F && strafe == 0.0F) {
         return new float[]{0.0F, 0.0F};
      }
      float desired = Mth.wrapDegrees(desiredYaw);
      float closest = Float.MAX_VALUE;
      float bestForward = forward;
      float bestStrafe = strafe;
      for (float candidateForward = -1.0F; candidateForward <= 1.0F; candidateForward++) {
         for (float candidateStrafe = -1.0F; candidateStrafe <= 1.0F; candidateStrafe++) {
            if (candidateForward == 0.0F && candidateStrafe == 0.0F) {
               continue;
            }
            float direction = Mth.wrapDegrees((float)Math.toDegrees(MovementUtil.getDirection(baseYaw, candidateForward, candidateStrafe)));
            float difference = Math.abs(Mth.wrapDegrees(desired - direction));
            if (difference < closest) {
               closest = difference;
               bestForward = candidateForward;
               bestStrafe = candidateStrafe;
            }
         }
      }
      return new float[]{bestForward, bestStrafe};
   }

   /** OpenAdjust scaffold center bias: redirect only in the 10-55 degree side band. */
   public static float scaffoldCenterBias(float desiredYaw, float towardCenterYaw, boolean enabled) {
      if (!enabled) {
         return desiredYaw;
      }
      float difference = Math.abs(Mth.wrapDegrees(towardCenterYaw - desiredYaw));
      if (difference > 10.0F && difference <= 55.0F) {
         return towardCenterYaw;
      }
      return desiredYaw;
   }

   /** Predict a vanilla motion continuation without collision resolution. */
   public static Vec3 predictPlayerPosition(Vec3 position, double motionX, double motionY, double motionZ, int ticks) {
      int count = Math.max(0, ticks);
      return new Vec3(position.x + motionX * count, position.y + motionY * count, position.z + motionZ * count);
   }

   /** Intave-style randomized movement key fallback; deterministic for a supplied seed. */
   public static float[] randomizeDirections(float forward, float strafe, long seed) {
      Random random = new Random(seed);
      int direction = random.nextInt(8);
      float angle = direction * 45.0F;
      float radians = (float)Math.toRadians(angle);
      return new float[]{Math.round(Math.cos(radians)), Math.round(Math.sin(radians))};
   }

   /** Keep movement inside a conservative speed cap while preserving direction. */
   public static float[] moveFixIntave(float forward, float strafe, float yaw, float maxSpeed) {
      float speed = Math.min(1.0F, Math.max(0.0F, maxSpeed));
      return new float[]{forward * speed, strafe * speed};
   }

   /** Silent server movement variant; movement keys are not changed for rendering. */
   public static float[] silentMoveFixIntave(float forward, float strafe, float yaw) {
      return snapMovement(forward, strafe, yaw, yaw);
   }
}
