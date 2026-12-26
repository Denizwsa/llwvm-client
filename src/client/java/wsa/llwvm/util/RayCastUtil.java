package wsa.llwvm.util;

import wsa.llwvm.util.rotation.Rotation;
import wsa.llwvm.util.rotation.RotationUtil;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class RayCastUtil implements IMinecraft {
   public static BlockHitResult rayTraceBlock(double blockReachDistance, float yaw, float pitch) {
      Minecraft mc = Minecraft.getInstance();
      Vec3 position = mc.player.getEyePosition(1.0F);
      Vec3 lookVec = RotationUtil.getVectorForRotation(yaw, pitch);
      Vec3 vec = position.add(lookVec.x * blockReachDistance, lookVec.y * blockReachDistance, lookVec.z * blockReachDistance);
      // 1.8.9 rayTraceBlocks(..., returnLastUncollidableBlock=true) returns a
      // MISS MovingObjectPosition rather than null when no block was hit; callers
      // check typeOfHit. Return the clip result (BLOCK or MISS) unchanged.
      return mc.level.clip(new ClipContext(position, vec, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
   }

   public static EntityHitResult rayTraceEntity(double range, Rotation rotations) {
      if (rotations == null) {
         return null;
      }

      Minecraft mc = Minecraft.getInstance();
      Entity player = mc.getCameraEntity();
      if (player != null && mc.level != null) {
         float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
         Vec3 eyeHeight = player.getEyePosition(partialTicks);
         Vec3 looks = RotationUtil.getVectorForRotation(rotations.yaw(), rotations.pitch());
         Vec3 vec = eyeHeight.add(looks.x * range, looks.y * range, looks.z * range);
         AABB search = player.getBoundingBox()
            .move(looks.x * range, looks.y * range, looks.z * range)
            .inflate(1.0, 1.0, 1.0);
         List<Entity> list = mc.level.getEntities(player, search, e -> e.isAlive() && !e.isSpectator() && e.isPickable());
         EntityHitResult mop = null;

         for (Entity entity : list) {
            if (entity instanceof LivingEntity) {
               // 1.8.9 getCollisionBorderSize() == 1.21.11 getPickRadius()
               // (EntityMixin routes it through EntityCollisionBorderSizeEvent,
               // so GhostHand's hitbox expansion applies here too).
               float borderSize = entity.getPickRadius() - 0.075F;
               AABB axisalignedbb = entity.getBoundingBox().inflate(borderSize, borderSize, borderSize);
               var intercept = axisalignedbb.clip(eyeHeight, vec);
               if (intercept.isPresent() && axisalignedbb.contains(eyeHeight)) {
                  if (range >= 0.0) {
                     mop = new EntityHitResult(entity, intercept.get());
                     range = 0.0;
                  }
               } else if (intercept.isPresent()) {
                  double distance = eyeHeight.distanceTo(intercept.get());
                  if (distance < range || range == 0.0) {
                     if (entity == player.getVehicle()) {
                        if (range == 0.0) {
                           mop = new EntityHitResult(entity, intercept.get());
                        }
                     } else {
                        mop = new EntityHitResult(entity, intercept.get());
                        range = distance;
                     }
                  }
               }
            }
         }

         return mop;
      } else {
         return null;
      }
   }
}
