package wsa.llwvm.util.player;

import wsa.llwvm.WsamiawClient;
import wsa.llwvm.core.eventbus.event.impl.player.PlayerMoveEvent;
import wsa.llwvm.util.IMinecraft;
import wsa.llwvm.util.other.MathUtil;
import wsa.llwvm.util.packet.PacketUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Movement helpers ported to the 1.21.11 input model.
 *
 * <p>1.8.9 read/wrote {@code movementInput.moveForward/moveStrafe} directly.
 * 1.21.11 exposes that as {@code player.input.getMoveVector()} (x = strafe,
 * y = forward) plus the boolean {@code Input} record in
 * {@code player.input.keyPresses}. {@link #fixMovement(float)} therefore
 * installs a {@link ClientInput} whose move vector is the snapped one (its
 * {@code tick()} is a no-op so vanilla does not overwrite it from the keys)
 * instead of mutating fields that no longer exist.
 */
public final class MovementUtil implements IMinecraft {
   // vClip packets carry an explicit onGround flag that MUST reach the
   // server untouched (e.g. OldNcp's stage-0 fall-damage spam relies on
   // onGround=false packets accumulating fall distance). Send-side
   // onGround spoofs in flight modes skip packets marked here.
   private static final Set<Packet<?>> VCLIP_PACKETS =
      Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

   public static boolean isVClipPacket(Packet<?> packet) {
      return VCLIP_PACKETS.contains(packet);
   }

   private static LocalPlayer player() {
      return Minecraft.getInstance().player;
   }

   static float moveForward() {
      return player().input.getMoveVector().y;
   }

   /** Fresh key-state movement check (physical KeyMappings, not last tick's cached vector). */
   public static boolean isMovingKeysDown() {
      var options = Minecraft.getInstance().options;
      return options.keyUp.isDown() || options.keyDown.isDown() || options.keyLeft.isDown() || options.keyRight.isDown();
   }

   static float moveStrafe() {
      return player().input.getMoveVector().x;
   }

   public static float getDirection() {
      return getDirection(player().getYRot(), moveForward(), moveStrafe());
   }

   public static float getDirection(float rotationYaw, double moveForward, double moveStrafing) {
      if (moveForward < 0.0) {
         rotationYaw += 180.0F;
      }

      float forward = 1.0F;
      if (moveForward < 0.0) {
         forward = -0.5F;
      } else if (moveForward > 0.0) {
         forward = 0.5F;
      }

      if (moveStrafing > 0.0) {
         rotationYaw -= 90.0F * forward;
      } else if (moveStrafing < 0.0) {
         rotationYaw += 90.0F * forward;
      }

      return (float)Math.toRadians(rotationYaw);
   }

   public static float getDirectionFromMoveKeys() {
      Minecraft mc = Minecraft.getInstance();
      float rotationYaw = player().getYRot();
      int moveForward = 0;
      int moveStrafing = 0;
      if (mc.options.keyUp.isDown()) {
         moveForward++;
      }

      if (mc.options.keyDown.isDown()) {
         moveForward--;
      }

      if (mc.options.keyLeft.isDown()) {
         moveStrafing++;
      }

      if (mc.options.keyRight.isDown()) {
         moveStrafing--;
      }

      if (moveForward < 0) {
         rotationYaw += 180.0F;
      }

      float forward = 1.0F;
      if (moveForward < 0) {
         forward = -0.5F;
      } else if (moveForward > 0) {
         forward = 0.5F;
      }

      if (moveStrafing > 0) {
         rotationYaw -= 90.0F * forward;
      } else if (moveStrafing < 0) {
         rotationYaw += 90.0F * forward;
      }

      return (float)Math.toRadians(rotationYaw);
   }

   public static double getBlocksPerSecond() {
      LocalPlayer player = player();
      // 1.21.11 has no client Timer/timerSpeed; the old speed factor is 1.
      return MathUtil.roundToPlace(
            Math.abs(new Vec3(player.xo, 0.0, player.zo).distanceTo(new Vec3(player.getX(), 0.0, player.getZ())) * 20.0), 2
         );
   }

   public static int getVerticalOffsetMultiplier() {
      Minecraft mc = Minecraft.getInstance();
      int offset = 0;
      if (mc.options.keyShift.isDown()) {
         offset--;
      }

      if (mc.options.keyJump.isDown()) {
         offset++;
      }

      return offset;
   }

   public static double getLastDist() {
      LocalPlayer player = player();
      double xDist = player.getX() - player.xo;
      double zDist = player.getZ() - player.zo;
      return Math.sqrt(xDist * xDist + zDist * zDist);
   }

   /**
    * Snapped move vector installed by fixMovement. The 1.8.9 original simply
    * rewrote movementInput.moveForward/moveStrafe in place; on 1.21.11 the
    * equivalent writable surface during applyInput is (zza, xxa) plus the
    * move vector reported to the rest of the tick. We therefore keep the
    * original KeyboardInput installed (its tick/keyPresses stay live for
    * sprint/sneak/jump packets) and only override the reported move vector.
    * applyInput's TAIL hook reads this vector for PlayerPreStrafeEvent and
    * rewrites zza/xxa itself, so no stale snapped input can leak across
    * ticks: the override is consumed and cleared there every tick.
    */
   private static boolean moveFixActive;
   private static float fixForward;
   private static float fixStrafe;

   // Snapped sector for THIS tick's ServerboundPlayerInputPacket correction
   // (see LocalPlayerMixin sendPosition HEAD): vanilla sends the raw key
   // booleans at tick HEAD, but travel used the snapped vector - Grim
   // replays movement from the input packet, so the two must agree.
   private static boolean packetSectorValid;
   private static float packetForward;
   private static float packetStrafe;

   public static void markPacketSector(float forward, float strafe) {
      packetForward = forward;
      packetStrafe = strafe;
      packetSectorValid = true;
   }

   public static boolean hasPacketSector() {
      return packetSectorValid;
   }

   /** Returns {forward, strafe} and clears the per-tick sector. */
   public static float[] consumePacketSector() {
      packetSectorValid = false;
      return new float[]{packetForward, packetStrafe};
   }

   /** True while a snapped vector is pending for the current applyInput. */
   public static boolean isMoveFixActive() {
      return moveFixActive;
   }

   public static float getFixedForward() {
      return fixForward;
   }

   public static float getFixedStrafe() {
      return fixStrafe;
   }

   /** Clears the pending snapped vector; called by applyInput after use. */
   public static void clearMoveFix() {
      moveFixActive = false;
      fixForward = 0.0F;
      fixStrafe = 0.0F;
   }

   public static void restoreOriginalInput() {
      // No replacement input is ever installed any more (see field docs);
      // retained for callers that restore after a cancelled sendPosition.
      clearMoveFix();
      // A tick cancelled at PreUpdate never reaches applyInput's sector
      // consume; drop the stale sector here (runs every PostNetwork) so
      // next tick's keyPresses rewrite cannot apply last tick's snap.
      packetSectorValid = false;
      clearAttackSprintReset();
      clearSprintSuppress();
   }

   /**
    * Set when Player.attack reset sprinting this tick (sprint hit). Modern
    * vanilla immediately re-sprints in aiStep (sprint key held), which would
    * swallow the STOP_SPRINTING packet entirely; LocalPlayerMixin holds the
    * flag down until sendPosition has emitted it, restoring the 1.8.9 order
    * (attack packet, STOP_SPRINTING, position packet). Cleared with the
    * other per-tick fix state on PostNetworkUpdate.
    */
   private static boolean attackSprintResetPending;

   public static void markAttackSprintReset() {
      attackSprintResetPending = true;
   }

   public static boolean isAttackSprintResetPending() {
      return attackSprintResetPending;
   }

   public static void clearAttackSprintReset() {
      attackSprintResetPending = false;
   }

   /**
    * Set by SprintModule while KillAura is engaged on a target (and Keep
    * Sprint does not preserve sprint): holds sprint down for the tick even
    * between hits, because vanilla aiStep would otherwise re-enable it from
    * the sprint key before the next attack lands.
    */
   private static boolean sprintSuppressActive;

   public static void markSprintSuppress() {
      sprintSuppressActive = true;
   }

   public static boolean isSprintSuppressed() {
      return sprintSuppressActive;
   }

   public static void clearSprintSuppress() {
      sprintSuppressActive = false;
   }

   public static void fixMovement(float yaw) {
      LocalPlayer player = player();
      if (player == null || player.input == null) {
         return;
      }
      Vec2 vector = player.input.getMoveVector();
      float forward = vector.y;
      float strafe = vector.x;
      if (forward == 0.0F && strafe == 0.0F) {
         clearMoveFix();
         return;
      }
      // The 1.8.9 movefix, ported directly (the only movefix path now -
      // the STRICT continuous branch and the ADVANCED branch were
      // removed): choose the -1/0/1 key combination whose direction at
      // the server yaw best matches the intended world direction, feed
      // travel that sector, and mark it so applyInput rewrites this
      // tick's input packet booleans to the same sector. 1.8.9 wrote
      // the snapped values into movementInput in place; the modern
      // equivalent is fixForward/fixStrafe + the keyPresses rewrite in
      // LocalPlayerMixin (single ServerboundPlayerInputPacket).
      double angle = Mth.wrapDegrees(Math.toDegrees(getDirection(player.getYRot(), forward, strafe)));
      float closestForward = 0.0F;
      float closestStrafe = 0.0F;
      float closestDifference = Float.MAX_VALUE;
      for (float predictedForward = -1.0F; predictedForward <= 1.0F; predictedForward++) {
         for (float predictedStrafe = -1.0F; predictedStrafe <= 1.0F; predictedStrafe++) {
            if (predictedStrafe != 0.0F || predictedForward != 0.0F) {
               double predictedAngle = Mth.wrapDegrees(Math.toDegrees(getDirection(yaw, predictedForward, predictedStrafe)));
               double difference = MathUtil.wrappedDifference(angle, predictedAngle);
               if (difference < closestDifference) {
                  closestDifference = (float)difference;
                  closestForward = predictedForward;
                  closestStrafe = predictedStrafe;
               }
            }
         }
      }
      if (player.isShiftKeyDown()) {
         closestStrafe *= 0.3F;
         closestForward *= 0.3F;
      }
      fixForward = closestForward;
      fixStrafe = closestStrafe;
      moveFixActive = true;
      markPacketSector(closestForward, closestStrafe);
   }

   /**
    * OpenAugustus 8-sector move fix. Returns {forward, strafe}. `preventInstantReverse`
    * suppresses a full instant reverse (originalForward - fixedForward == +-2).
    */
   public static float[] moveFix8(float forward, float strafe, float effectiveYaw,
                                  boolean sneaking, float sneakForwardMultiplier, float sneakStrafeMultiplier,
                                  boolean preventInstantReverse) {
      float originalForward = forward;
      float yaw = effectiveYaw + (forward < 0.0F ? 180.0F : 0.0F);
      float scale = forward < 0.0F ? -0.5F : forward > 0.0F ? 0.5F : 1.0F;
      if (strafe > 0.0F) yaw -= 90.0F * scale;
      if (strafe < 0.0F) yaw += 90.0F * scale;

      float angle = Mth.wrapDegrees(yaw);
      float outForward = 0.0F;
      float outStrafe = 0.0F;
      if (angle >= 22.5F && angle < 67.5F) {
         outStrafe += strafe; outForward += forward; outStrafe -= forward; outForward += strafe;
      } else if (angle >= 67.5F && angle < 112.5F) {
         outStrafe -= forward; outForward += strafe;
      } else if (angle >= 112.5F && angle < 157.5F) {
         outStrafe -= strafe; outForward -= forward; outStrafe -= forward; outForward += strafe;
      } else if (angle >= 157.5F || angle <= -157.5F) {
         outStrafe -= strafe; outForward -= forward;
      } else if (angle > -157.5F && angle <= -112.5F) {
         outStrafe -= strafe; outForward -= forward; outStrafe += forward; outForward -= strafe;
      } else if (angle > -112.5F && angle <= -67.5F) {
         outStrafe += forward; outForward -= strafe;
      } else if (angle > -67.5F && angle <= -22.5F) {
         outStrafe += strafe; outForward += forward; outStrafe += forward; outForward -= strafe;
      } else {
         outStrafe += strafe; outForward += forward;
      }

      outForward = clamp(outForward, -1.0F, 1.0F);
      outStrafe = clamp(outStrafe, -1.0F, 1.0F);
      if (sneaking) {
         outForward = clamp(outForward, -sneakForwardMultiplier, sneakForwardMultiplier);
         outStrafe = clamp(outStrafe, -sneakStrafeMultiplier, sneakStrafeMultiplier);
      }

      if (preventInstantReverse && !sneaking) {
         float reverse = originalForward - outForward;
         if (reverse >= 2.0F || reverse <= -2.0F) outForward = 0.0F;
      }

      return new float[]{outForward, outStrafe};
   }

   private static float clamp(float value, float min, float max) {
      return Math.max(min, Math.min(max, value));
   }

   public static double getSpeed() {
      Vec3 motion = player().getDeltaMovement();
      return Math.hypot(motion.x, motion.z);
   }

   public static double getSpeed(PlayerMoveEvent event) {
      return Math.hypot(event.getX(), event.getZ());
   }

   public static void strafe(double speed, float yaw) {
      LocalPlayer player = player();
      Vec3 motion = player.getDeltaMovement();
      player.setDeltaMovement(-Math.sin(Math.toRadians(yaw)) * speed, motion.y, Math.cos(Math.toRadians(yaw)) * speed);
   }

   public static void strafe(double speed) {
      float direction = getDirection();
      if (isMoveFixActive()) {
         // Tower/speed handlers call this during PlayerPreStrafeEvent: the
         // event vector is already snapped to server space, but raw input
         // is not - imposing raw-input direction while travel uses the
         // snapped vector diverges from both. Use the snapped sector at
         // the server yaw while the snap is pending.
         float serverYaw = player().getYRot();
         direction = getDirection(serverYaw, fixForward, fixStrafe);
      }
      LocalPlayer player = player();
      Vec3 motion = player.getDeltaMovement();
      player.setDeltaMovement(-Mth.sin(direction) * speed, motion.y, Mth.cos(direction) * speed);
   }

   public static void addStrafeSpeed(double speed) {
      float direction = getDirection();
      LocalPlayer player = player();
      Vec3 motion = player.getDeltaMovement();
      player.setDeltaMovement(motion.x - Mth.sin(direction) * speed, motion.y, motion.z + Mth.cos(direction) * speed);
   }

   public static void addSpeed(double speed) {
      float direction = (float)Math.toRadians(player().getYRot());
      LocalPlayer player = player();
      Vec3 motion = player.getDeltaMovement();
      player.setDeltaMovement(motion.x - Mth.sin(direction) * speed, motion.y, motion.z + Mth.cos(direction) * speed);
   }

   public static void strafe(PlayerMoveEvent moveEvent, double moveSpeed) {
      // Target strafe lives in the Krs KillAura on this base; the script API
      // only exposes the plain movement strafe.
      strafe(moveEvent, moveSpeed, player().getYRot(), moveStrafe(), moveForward());
   }

   public static void strafe(PlayerMoveEvent moveEvent, double moveSpeed, float pseudoYaw, double pseudoStrafe, double pseudoForward) {
      double forward = pseudoForward;
      double strafe = pseudoStrafe;
      float yaw = pseudoYaw;
      if (pseudoForward != 0.0) {
         if (pseudoStrafe > 0.0) {
            yaw = pseudoYaw + (pseudoForward > 0.0 ? -45 : 45);
         } else if (pseudoStrafe < 0.0) {
            yaw = pseudoYaw + (pseudoForward > 0.0 ? 45 : -45);
         }

         strafe = 0.0;
         if (pseudoForward > 0.0) {
            forward = 1.0;
         } else if (pseudoForward < 0.0) {
            forward = -1.0;
         }
      }

      if (strafe > 0.0) {
         strafe = 1.0;
      } else if (strafe < 0.0) {
         strafe = -1.0;
      }

      double mx = Math.cos(Math.toRadians(yaw + 90.0F));
      double mz = Math.sin(Math.toRadians(yaw + 90.0F));
      moveEvent.setX(forward * moveSpeed * mx + strafe * moveSpeed * mz);
      moveEvent.setZ(forward * moveSpeed * mz - strafe * moveSpeed * mx);
   }

   public static boolean isMoving() {
      // Fresh key states: getMoveVector() at PreUpdate/PlayerMoveEvent time
      // can still hold last tick's vector (ClientInput.tick rebuilds it
      // later in aiStep), which made fly/speed stages read stale input.
      return isMovingKeysDown();
   }

   public static void hClip(double offset) {
      float direction = getDirection();
      LocalPlayer player = player();
      player.setPos(player.getX() + -Mth.sin(direction) * offset, player.getY(), player.getZ() + Mth.cos(direction) * offset);
   }

   public static void hClip(float direction, double offset) {
      LocalPlayer player = player();
      player.setPos(player.getX() + -Mth.sin(direction) * offset, player.getY(), player.getZ() + Mth.cos(direction) * offset);
   }

   public static void vClip(double number) {
      LocalPlayer player = player();
      player.setPos(player.getX(), player.getY() + number, player.getZ());
   }

   public static void vClipPacket(double number) {
      LocalPlayer player = player();
      PacketUtil.sendNoEvent(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY() + number, player.getZ(), true, player.horizontalCollision));
   }

   public static void vClipPacket(double number, boolean ground) {
      LocalPlayer player = player();
      var packet = new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY() + number, player.getZ(), ground, player.horizontalCollision);
      VCLIP_PACKETS.add(packet);
      try {
         PacketUtil.send(packet);
      } finally {
         VCLIP_PACKETS.remove(packet);
      }
   }

   public static void vClipPacketNoEvent(double number, boolean ground) {
      LocalPlayer player = player();
      PacketUtil.sendNoEvent(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY() + number, player.getZ(), ground, player.horizontalCollision));
   }

   public static double predictMotion(double motion) {
      return predictMotion(motion, 1);
   }

   public static double predictMotion(double motion, int ticks) {
      double prediction = motion;

      for (int i = 0; i < ticks; i++) {
         prediction = (prediction - 0.08) * 0.98;
      }

      return prediction;
   }

   public static int predictMotionTicks(double motion) {
      int ticks = 0;

      for (double position = 0.0; position >= 0.0; ticks++) {
         position += motion;
         motion = predictMotion(motion);
      }

      return ticks - 1;
   }

   public static double getBaseMoveSpeed() {
      return getBaseMoveSpeed(0.2873);
   }

   public static double getBaseMoveSpeed(double base) {
      LocalPlayer player = player();
      if (player.hasEffect(MobEffects.SPEED)) {
         base *= 1.0 + 0.2 * (player.getEffect(MobEffects.SPEED).getAmplifier() + 1);
      }

      if (player.hasEffect(MobEffects.SLOWNESS)) {
         base /= 1.0 + 0.2 * (player.getEffect(MobEffects.SLOWNESS).getAmplifier() + 1);
      }

      return base;
   }
}
