package wsa.llwvm.util.rotation;

import wsa.llwvm.mixin.client.LocalPlayerAccessor;
import wsa.llwvm.util.IMinecraft;
import wsa.llwvm.util.RayCastUtil;
import wsa.llwvm.util.player.MovementUtil;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import javax.vecmath.Vector3d;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import wsa.llwvm.util.Tuple;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class RotationUtil implements IMinecraft {
   private static LocalPlayer player() {
      return Minecraft.getInstance().player;
   }

   /** Original 1.8.9 `lastReportedYaw`, which chooses the nearest 360°-equivalent yaw. */
   private static float lastReportedYaw(LocalPlayer player) {
      return ((LocalPlayerAccessor)player).getYRotLast();
   }

   public static float getYawAngle(Direction facing) {
      return switch (facing) {
         case UP, DOWN -> player().getYRot();
         case SOUTH -> 180.0F;
         case NORTH -> 0.0F;
         case EAST -> 90.0F;
         case WEST -> -90.0F;
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static Optional<Rotation> bruteforceRotation(Tuple<BlockPos, Direction> data, boolean strict, boolean invalidPitch) {
      float directionYaw = (float)Math.toDegrees(MovementUtil.getDirectionFromMoveKeys());

      for (float yaw = directionYaw - 180.0F; yaw <= directionYaw + 180.0F; yaw += 45.0F) {
         Optional<Float> optionalPitch = bruteforcePitch(data, yaw, strict, invalidPitch);
         if (optionalPitch.isPresent()) {
            return Optional.of(new Rotation(yaw, optionalPitch.get()));
         }
      }

      return Optional.empty();
   }

   public static Optional<Float> bruteforcePitch(Tuple<BlockPos, Direction> data, float yaw, boolean strict, boolean invalidPitch) {
      if (data == null) {
         return Optional.empty();
      }

      List<Float> pitches = new ArrayList<>();

      for (float f = 0.0F; f < (invalidPitch ? 180 : 90); f += 0.5F) {
         BlockHitResult mop = RayCastUtil.rayTraceBlock(4.5, yaw, f);
         if (mop != null
            && mop.getType() == HitResult.Type.BLOCK
            && mop.getBlockPos().equals(data.getA())
            && (!strict || mop.getDirection() == data.getB())) {
            pitches.add(f);
         }
      }

      return pitches.isEmpty() ? Optional.empty() : Optional.of(calculateMedian(pitches));
   }

   public static float calculateMedian(List<Float> list) {
      if (list.isEmpty()) {
         throw new IllegalArgumentException("Input list is empty");
      }

      Collections.sort(list);
      int size = list.size();
      if (size % 2 == 1) {
         return list.get(size / 2);
      }

      int mid = size / 2;
      return (list.get(mid - 1) + list.get(mid)) / 2.0F;
   }

   public static Rotation aimAtBlock(Tuple<BlockPos, Direction> blockData) {
      LocalPlayer player = player();
      double x = blockData.getA().getX() + 0.5 - player.getX() + blockData.getB().getStepX() / 2.0;
      double z = blockData.getA().getZ() + 0.5 - player.getZ() + blockData.getB().getStepZ() / 2.0;
      double y = blockData.getA().getY() + 0.5;
      double d1 = player.getY() + player.getEyeHeight() - y;
      double d3 = Math.sqrt(x * x + z * z);
      float yaw = (float)(Math.atan2(z, x) * 180.0 / Math.PI) - 90.0F;
      float pitch = (float)(Math.atan2(d1, d3) * 180.0 / Math.PI);
      if (yaw < 0.0F) {
         yaw += 360.0F;
      }

      return new Rotation(lastReportedYaw(player) + Mth.wrapDegrees(yaw - lastReportedYaw(player)), pitch);
   }

   public static float getRotationFromPosition(double x, double z) {
      LocalPlayer player = player();
      double xDiff = x - player.getX();
      double zDiff = z - player.getZ();
      return (float)(Math.atan2(zDiff, xDiff) * 180.0 / Math.PI) - 90.0F;
   }

   public static Rotation getRotationsFromPosition(double posX, double posY, double posZ) {
      LivingEntity player = player();
      double x = posX - player.getX();
      double y = posY - player.getY() - 0.5;
      double z = posZ - player.getZ();
      double dist = Math.sqrt(x * x + z * z);
      float yaw = (float)(Math.atan2(z, x) * 180.0 / Math.PI) - 90.0F;
      float pitch = (float)(-(Math.atan2(y, dist) * 180.0 / Math.PI));
      return new Rotation(yaw, pitch);
   }

   public static Rotation applySensitivityPatch(Rotation rotation, Rotation previousRotation) {
      float sensitivity = Minecraft.getInstance().options.sensitivity().get().floatValue();
      double multiplier = Math.pow(sensitivity * 0.6F + 0.2F, 3.0) * 8.0 * 0.15;
      float deltaYaw = (float)(Math.round((rotation.yaw() - previousRotation.yaw()) / multiplier) * multiplier);
      float deltaPitch = (float)(Math.round((rotation.pitch() - previousRotation.pitch()) / multiplier) * multiplier);
      return new Rotation(previousRotation.yaw() + deltaYaw, Math.clamp(previousRotation.pitch() + deltaPitch, -90.0F, 90.0F));
   }

   public static Rotation smooth(Rotation currentRotation, Rotation targetRotation, float turnSpeed) {
      float deltaYaw = Mth.wrapDegrees(targetRotation.yaw() - currentRotation.yaw());
      float deltaPitch = targetRotation.pitch() - currentRotation.pitch();
      float finalYaw = currentRotation.yaw() + (deltaYaw < 0.0F ? -turnSpeed : turnSpeed);
      float finalPitch = currentRotation.pitch() + (deltaPitch < 0.0F ? -turnSpeed : turnSpeed);
      if (Math.abs(deltaYaw) < turnSpeed) {
         finalYaw = targetRotation.yaw();
      }

      if (Math.abs(deltaPitch) < turnSpeed) {
         finalPitch = targetRotation.pitch();
      }

      // Wrapped: an unwrapped accumulated yaw spins the model and makes the
      // packet yaw jump whole turns ("360 atıp öyle alıyo").
      return new Rotation(Mth.wrapDegrees(finalYaw), finalPitch);
   }

   // Humanizer state: reseeded whenever the aim target moves, so the
   // wobble belongs to one aim movement instead of repeating forever.
   private static float humanSeed;
   private static float humanLastTargetYaw = Float.NaN;
   private static float humanLastTargetPitch = Float.NaN;
   private static float humanOvershootYaw;
   private static float humanOvershootPitch;

   /**
    * Human-like aim: speed follows a bell curve over the movement (slow
    * start, fast mid-flight, slow settle), the rate wobbles per tick with
    * smooth noise, and the last few degrees overshoot then correct back -
    * the traits that separate real mouse aim from a linear clamp.
    * Callers quantize with {@link #applySensitivityPatch} only when the
    * sensitivity fix is enabled (quantizing here made it identical to
    * SMOOTH at low mouse sensitivity).
    */
   public static Rotation humanized(Rotation currentRotation, Rotation targetRotation, float maxTurn) {
      float targetYaw = targetRotation.yaw();
      float targetPitch = targetRotation.pitch();
      if (Float.isNaN(humanLastTargetYaw)
         || Math.abs(Mth.wrapDegrees(targetYaw - humanLastTargetYaw)) > 2.0F
         || Math.abs(targetPitch - humanLastTargetPitch) > 2.0F) {
         humanSeed = (float)(Math.random() * 2048.0);
         humanOvershootYaw = 0.0F;
         humanOvershootPitch = 0.0F;
      }
      humanLastTargetYaw = targetYaw;
      humanLastTargetPitch = targetPitch;

      float deltaYaw = Mth.wrapDegrees(targetYaw - currentRotation.yaw()) + humanOvershootYaw;
      float deltaPitch = targetPitch - currentRotation.pitch() + humanOvershootPitch;
      float error = Math.max(Math.abs(deltaYaw), Math.abs(deltaPitch));

      // Bell over the movement: 0 at the target, 1 in the middle.
      float t = Math.clamp(error / 30.0F, 0.0F, 1.0F);
      float bell = 4.0F * t * (1.0F - t);
      long tick = player() != null ? player().tickCount : 0L;
      // Per-tick rate variance (smooth, not white noise) so no two movements
      // are identical.
      float wobble = (float)Math.sin(humanSeed + tick * 0.73F) * 0.35F + (float)Math.sin(humanSeed * 1.7F + tick * 0.29F) * 0.2F;
      float speed = maxTurn * (0.18F + 1.05F * bell) * (1.0F + wobble * 0.4F);
      speed = Math.max(speed, 0.5F);

      float rate = 0.35F + 0.35F * bell;
      float stepYaw = Math.clamp(deltaYaw * rate, -speed, speed);
      float stepPitch = Math.clamp(deltaPitch * rate * 0.8F, -speed * 0.8F, speed * 0.8F);

      // Overshoot: fast approach to a close target pushes past it slightly,
      // then the next ticks correct back (decays geometrically).
      if (error > 0.4F && error < 4.0F) {
         humanOvershootYaw = humanOvershootYaw * 0.55F + Math.signum(deltaYaw) * Math.min(0.9F, error * 0.18F) * 0.55F;
         humanOvershootPitch = humanOvershootPitch * 0.55F + Math.signum(deltaPitch) * Math.min(0.5F, error * 0.10F) * 0.55F;
      } else {
         humanOvershootYaw *= 0.6F;
         humanOvershootPitch *= 0.6F;
      }

      // Micro jitter, strongest mid-flight.
      float jitter = 0.06F + 0.22F * bell;
      float jitterYaw = (float)Math.sin(humanSeed * 2.3F + tick * 1.9F) * jitter;
      float jitterPitch = (float)Math.cos(humanSeed * 1.3F + tick * 1.6F) * jitter * 0.7F;

      return new Rotation(
         Mth.wrapDegrees(currentRotation.yaw() + stepYaw + jitterYaw),
         Math.clamp(currentRotation.pitch() + stepPitch + jitterPitch, -90.0F, 90.0F));
   }

   public static Vec3 getVectorForRotation(float yaw, float pitch) {
      double f = Math.cos(Math.toRadians(-yaw) - Math.PI);
      double f1 = Math.sin(Math.toRadians(-yaw) - Math.PI);
      double f2 = -Math.cos(Math.toRadians(-pitch));
      double f3 = Math.sin(Math.toRadians(-pitch));
      return new Vec3(f1 * f2, f3, f * f2);
   }

   public static Entity rayTraceEntity(double range, Rotation rotations) {
      Minecraft mc = Minecraft.getInstance();
      Entity player = mc.getCameraEntity();
      if (player != null && mc.level != null) {
         float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
         Vec3 eyeHeight = player.getEyePosition(partialTicks);
         Vec3 looks = getVectorForRotation(rotations.yaw(), rotations.pitch());
         Vec3 vec = eyeHeight.add(looks.x * range, looks.y * range, looks.z * range);
         AABB search = player.getBoundingBox()
            .move(looks.x * range, looks.y * range, looks.z * range)
            .inflate(1.0, 1.0, 1.0);
         List<Entity> list = mc.level.getEntities(player, search, e -> e.isAlive() && !e.isSpectator() && e.isPickable());
         Entity raycastedEntity = null;

         for (Entity entity : list) {
            if (entity instanceof LivingEntity) {
               float borderSize = entity.getPickRadius() - 0.075F;
               AABB axisalignedbb = entity.getBoundingBox().inflate(borderSize, borderSize, borderSize);
               var movingobjectposition = axisalignedbb.clip(eyeHeight, vec);
               if (axisalignedbb.contains(eyeHeight)) {
                  if (range >= 0.0) {
                     raycastedEntity = entity;
                     range = 0.0;
                  }
               } else if (movingobjectposition.isPresent()) {
                  double distance = eyeHeight.distanceTo(movingobjectposition.get());
                  if (distance < range || range == 0.0) {
                     if (entity == player.getVehicle()) {
                        if (range == 0.0) {
                           raycastedEntity = entity;
                        }
                     } else {
                        raycastedEntity = entity;
                        range = distance;
                     }
                  }
               }
            }
         }

         return raycastedEntity;
      } else {
         return null;
      }
   }

   public static Rotation calculateRotationToEntity(LivingEntity entity) {
      return calculateRotationToEntity(entity, entity.getEyeHeight(), player().getEyeHeight());
   }

   public static Rotation calculateRotationToEntity(LivingEntity entity, float entityHeight) {
      return calculateRotationToEntity(entity, entityHeight, player().getEyeHeight());
   }

   public static Rotation calculateRotationToEntity(LivingEntity entity, float entityHeight, float playerHeight) {
      LocalPlayer player = player();
      double x = entity.xo + (entity.getX() - entity.xo) - player.getX();
      double y = entity.yo + (entity.getY() - entity.yo) + entityHeight - (player.getY() + playerHeight);
      double z = entity.zo + (entity.getZ() - entity.zo) - player.getZ();
      double distanceSqrt = Math.sqrt(x * x + z * z);
      float pitch = (float)(-Math.toDegrees(Math.atan2(y, distanceSqrt)));
      if (!Float.isFinite(pitch)) {
         pitch = 0.0F;
      }
      float yaw;
      if (distanceSqrt < 1.0E-4 || !Double.isFinite(distanceSqrt)) {
         yaw = lastReportedYaw(player);
      } else {
         yaw = (float)Math.toDegrees(Math.acos(Math.clamp(z / distanceSqrt, -1.0, 1.0)));
         if (x > 0.0) {
            yaw = -yaw;
         }
      }

      float outPitch = Math.clamp(player.getXRot() + Mth.wrapDegrees(pitch - player.getXRot()), -90.0F, 90.0F);
      if (!Float.isFinite(outPitch)) {
         outPitch = player.getXRot();
      }
      return new Rotation(lastReportedYaw(player) + Mth.wrapDegrees(yaw - lastReportedYaw(player)), outPitch);
   }

   public static Rotation getRotation(Vector3d playerPosition, Vector3d targetPosition) {
      LocalPlayer player = player();
      double x = targetPosition.x - playerPosition.x;
      double y = targetPosition.y - playerPosition.y;
      double z = targetPosition.z - playerPosition.z;
      double distanceSqrt = Math.sqrt(x * x + z * z);
      float pitch = (float)(-Math.toDegrees(Math.atan2(y, distanceSqrt)));
      if (!Float.isFinite(pitch)) {
         pitch = 0.0F;
      }
      float yaw;
      if (distanceSqrt < 1.0E-4 || !Double.isFinite(distanceSqrt)) {
         yaw = player.getYRot();
      } else {
         yaw = (float)Math.toDegrees(Math.acos(Math.clamp(z / distanceSqrt, -1.0, 1.0)));
         if (x > 0.0) {
            yaw = -yaw;
         }
      }

      float outPitch = Math.clamp(player.getXRot() + Mth.wrapDegrees(pitch - player.getXRot()), -90.0F, 90.0F);
      if (!Float.isFinite(outPitch)) {
         outPitch = player.getXRot();
      }
      float lastReported = lastReportedYaw(player);
      return new Rotation(lastReported + Mth.wrapDegrees(yaw - lastReported), outPitch);
   }

}
