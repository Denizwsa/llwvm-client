package wsa.llwvm.util.rotation;

import wsa.llwvm.util.IMinecraft;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class SplashAim implements IMinecraft {
   private static final int MAX_TICKS = 20;
   private static final double TICK_COST = 0.015;

   private SplashAim() {
   }

   public static SplashAim.Throw best(double groundY, boolean flying) {
      LocalPlayer player = player();
      double[][][] feet = flying
         ? new double[][][]{predictFeet(player, groundY, true, false), predictFeet(player, groundY, false, false)}
         : new double[][][]{predictFeet(player, groundY, true, true)};
      List<Entity> others = others(player);
      SplashAim.Throw best = null;

      for (float pitch = 90.0F; pitch >= -90.0F; pitch -= 10.0F) {
         for (float offset = 0.0F; offset < 360.0F; offset += 20.0F) {
            best = better(best, simulate(player, player.getYRot() + (offset > 180.0F ? offset - 360.0F : offset), pitch, feet, others));
         }
      }

      if (best == null) {
         return null;
      }

      Rotation coarse = best.rotation();

      for (float dp = -10.0F; dp <= 10.0F; dp += 2.5F) {
         for (float dy = -10.0F; dy <= 10.0F; dy += 5.0F) {
            best = better(best, simulate(player, coarse.yaw() + dy, Math.clamp(coarse.pitch() + dp, -90.0F, 90.0F), feet, others));
         }
      }

      return best.potency() > 0.0 ? best : null;
   }

   private static SplashAim.Throw better(SplashAim.Throw best, SplashAim.Throw candidate) {
      return candidate == null || best != null && !(candidate.score() > best.score()) ? best : candidate;
   }

   private static SplashAim.Throw simulate(LocalPlayer player, float yaw, float pitch, double[][][] paths, List<Entity> others) {
      SplashAim.Throw worst = null;

      for (double[][] feet : paths) {
         SplashAim.Throw candidate = simulate(player, yaw, pitch, feet, others);
         if (candidate == null) {
            return null;
         }

         worst = worst == null
            ? candidate
            : new SplashAim.Throw(worst.rotation(), Math.min(worst.potency(), candidate.potency()), Math.max(worst.ticks(), candidate.ticks()));
      }

      return worst;
   }

   private static SplashAim.Throw simulate(LocalPlayer player, float yaw, float pitch, double[][] feet, List<Entity> others) {
      Rotation rotation = new Rotation(yaw, pitch);
      float yawRad = yaw / 180.0F * (float) Math.PI;
      float pitchRad = pitch / 180.0F * (float) Math.PI;
      double x = feet[0][0] - Mth.cos(yawRad) * 0.16F;
      double y = feet[0][1] + player.getEyeHeight() - 0.1F;
      double z = feet[0][2] - Mth.sin(yawRad) * 0.16F;
      double mx = -Mth.sin(yawRad) * Mth.cos(pitchRad);
      double mz = Mth.cos(yawRad) * Mth.cos(pitchRad);
      double my = -Mth.sin((pitch - 20.0F) / 180.0F * (float) Math.PI);
      double length = Math.sqrt(mx * mx + my * my + mz * mz);
      mx = mx / length * 0.5;
      my = my / length * 0.5;
      mz = mz / length * 0.5;

      for (int tick = 1; tick <= 20; tick++) {
         Vec3 start = new Vec3(x, y, z);
         Vec3 end = new Vec3(x + mx, y + my, z + mz);
         BlockHitResult block = rayTrace(start, end);
         Vec3 to = block != null ? block.getLocation() : end;
         AABB self = box(feet[Math.min(tick, feet.length - 1)]);
         if (tick >= 5 && self.inflate(0.3, 0.3, 0.3).clip(start, to).isPresent()) {
            return landsOnBlock(x, y, z, mx, my, mz) ? new SplashAim.Throw(rotation, 1.0, tick) : null;
         }

         boolean hit = block != null;

         for (Entity other : others) {
            double ahead = tick + 1;
            AABB box = other.getBoundingBox()
               .move((other.getX() - other.xo) * ahead, 0.0, (other.getZ() - other.zo) * ahead)
               .inflate(0.3, 0.3, 0.3);
            if (box.clip(start, to).isPresent()) {
               hit = true;
               break;
            }
         }

         if (hit) {
            return new SplashAim.Throw(rotation, potency(x, y, z, self), tick);
         }

         x += mx;
         y += my;
         z += mz;
         double drag = level().getBlockState(BlockPos.containing(x, y, z)).getFluidState().is(FluidTags.WATER) ? 0.8 : 0.99;
         mx *= drag;
         my *= drag;
         mz *= drag;
         my -= 0.05;
      }

      return null;
   }

   private static boolean landsOnBlock(double x, double y, double z, double mx, double my, double mz) {
      while (y > 0.0) {
         BlockHitResult block = rayTrace(new Vec3(x, y, z), new Vec3(x + mx, y + my, z + mz));
         if (block != null) {
            return true;
         }

         x += mx;
         y += my;
         z += mz;
         mx *= 0.99;
         my = my * 0.99 - 0.05;
         mz *= 0.99;
      }

      return false;
   }

   private static double potency(double x, double y, double z, AABB self) {
      AABB splash = new AABB(x - 0.125, y, z - 0.125, x + 0.125, y + 0.25, z + 0.125).inflate(4.0, 2.0, 4.0);
      if (!splash.intersects(self)) {
         return 0.0;
      }

      double fx = (self.minX + self.maxX) / 2.0;
      double fz = (self.minZ + self.maxZ) / 2.0;
      double distance = Math.sqrt((x - fx) * (x - fx) + (y - self.minY) * (y - self.minY) + (z - fz) * (z - fz));
      return distance < 4.0 ? 1.0 - distance / 4.0 : 0.0;
   }

   private static AABB box(double[] feet) {
      return new AABB(feet[0] - 0.3, feet[1], feet[2] - 0.3, feet[0] + 0.3, feet[1] + 1.8, feet[2] + 0.3);
   }

   private static List<Entity> others(LocalPlayer player) {
      List<Entity> others = new ArrayList<>();

      for (Entity entity : level().entitiesForRendering()) {
         if (entity != player && entity.isAlive() && entity.isPickable() && entity.distanceToSqr(player) < 144.0) {
            others.add(entity);
         }
      }

      return others;
   }

   private static double[][] predictFeet(LocalPlayer player, double groundY, boolean moving, boolean gravity) {
      double[][] feet = new double[22][];
      AABB box = player.getBoundingBox();
      double floor = Math.min(groundY, box.minY);
      double vx = moving ? player.getX() - player.xo : 0.0;
      double vz = moving ? player.getZ() - player.zo : 0.0;
      double vy = !moving ? 0.0 : (gravity ? (player.onGround() ? 0.0 : player.getDeltaMovement().y) : player.getY() - player.yo);

      for (int i = 0; i < feet.length; i++) {
         if (collides(player, box.move(vx, 0.0, 0.0))) {
            vx = 0.0;
         } else {
            box = box.move(vx, 0.0, 0.0);
         }

         if (collides(player, box.move(0.0, 0.0, vz))) {
            vz = 0.0;
         } else {
            box = box.move(0.0, 0.0, vz);
         }

         if (collides(player, box.move(0.0, vy, 0.0))) {
            vy = 0.0;
         } else {
            box = box.move(0.0, vy, 0.0);
         }

         if (gravity) {
            vy = (vy - 0.08) * 0.98;
            if (box.minY < floor) {
               box = box.move(0.0, floor - box.minY, 0.0);
               vy = 0.0;
            }
         }

         feet[i] = new double[]{(box.minX + box.maxX) / 2.0, box.minY, (box.minZ + box.maxZ) / 2.0};
      }

      return feet;
   }

   private static boolean collides(LocalPlayer player, AABB box) {
      return !level().noCollision(player, box);
   }

   private static LocalPlayer player() {
      return Minecraft.getInstance().player;
   }

   private static ClientLevel level() {
      return Minecraft.getInstance().level;
   }

   private static BlockHitResult rayTrace(Vec3 from, Vec3 to) {
      var hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player()));
      return hit.getType() == HitResult.Type.BLOCK ? hit : null;
   }

   public record Throw(Rotation rotation, double potency, int ticks) {
      double score() {
         return this.potency - this.ticks * 0.015;
      }
   }
}
