package wsa.llwvm.game.wrapper;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * gg-internal wrapper over {@link MultiPlayerGameMode} (1.21.11 successor of PlayerControllerMP).
 * Method names are kept stable; signatures use 1.21.11 types. Where 1.8.9 had no direct
 * equivalent (currentPlayerItem, block reach) the behaviour is preserved via the selected
 * inventory slot / the block-interaction-range attribute.
 */
public final class WrapperPlayerControllerMP {
   private static final MethodHandle SYNC_CURRENT_PLAY_ITEM_METHOD;
   private static final MethodHandle DESTROY_PROGRESS_GETTER;
   private static final MethodHandle DESTROY_PROGRESS_SETTER;
   private static final MethodHandle DESTROY_DELAY_GETTER;
   private static final MethodHandle DESTROY_DELAY_SETTER;
   private final MultiPlayerGameMode instance;

   public int getCurrentPlayerItem() {
      LocalPlayer player = Minecraft.getInstance().player;
      return player == null ? 0 : player.getInventory().getSelectedSlot();
   }

   public void setCurrentPlayerItem(int value) {
      LocalPlayer player = Minecraft.getInstance().player;
      if (player != null) {
         player.getInventory().setSelectedSlot(value);
      }
   }

   public boolean isPlayerRightClickingOnEntity(Player player, Entity target, HitResult mop) {
      this.syncCurrentPlayItem();
      Vec3 vec3 = mop == null
         ? Vec3.ZERO
         : new Vec3(
            mop.getLocation().x - target.getX(),
            mop.getLocation().y - target.getY(),
            mop.getLocation().z - target.getZ()
         );
      var connection = Minecraft.getInstance().getConnection();
      if (connection != null) {
         connection.send(new net.minecraft.network.protocol.game.ServerboundInteractPacket(target.getId(), InteractionHand.MAIN_HAND, vec3, false));
      }
      boolean notSpectator = !player.isSpectator();
      return notSpectator && target.interact(player, InteractionHand.MAIN_HAND, vec3).consumesAction();
   }

   public void updateController() {
      // No per-tick controller hook in 1.21.11 MultiPlayerGameMode (handled by Minecraft.tick).
   }

   public void windowClick(int windowId, int slotId, int mouseButton, int mode, LocalPlayer player) {
      ContainerInput type = mode >= 0 && mode < ContainerInput.values().length ? ContainerInput.values()[mode] : ContainerInput.PICKUP;
      // TODO(krs): wsa.llwvm.util.player.InventoryUtil ports with the inventory module
      this.instance.handleContainerInput(windowId, slotId, mouseButton, type, player);
   }

   public void syncCurrentPlayItem() {
      try {
         SYNC_CURRENT_PLAY_ITEM_METHOD.invoke((MultiPlayerGameMode)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public boolean onPlayerRightClick(LocalPlayer player, Level world, ItemStack stack, BlockPos blockPos, Direction facing, Vec3 vec) {
      BlockHitResult hit = new BlockHitResult(vec, facing, blockPos, false);
      // 1.21.11 useItemOn derives the stack from the REAL selected slot and
      // predicts locally with it. Scaffold's spoof passes a stack from a
      // different slot: prediction PASSes on the client (no ghost block)
      // while the server, whose held slot was spoofed, places it - the
      // client then falls through the server block (Phase/GroundSpoof).
      // Temporarily select the stack's slot so prediction and server agree,
      // then restore (+ sync sends the restore SetCarriedItem packet).
      int desired = -1;
      for (int i = 0; i < 9; i++) {
         if (player.getInventory().getItem(i) == stack) {
            desired = i;
            break;
         }
      }
      if (desired < 0 && stack != null && !stack.isEmpty()) {
         for (int i = 0; i < 9; i++) {
            ItemStack held = player.getInventory().getItem(i);
            if (!held.isEmpty() && held.is(stack.getItem())) {
               desired = i;
               break;
            }
         }
      }
      int previous = player.getInventory().getSelectedSlot();
      if (desired >= 0 && desired != previous) {
         player.getInventory().setSelectedSlot(desired);
         try {
            return this.instance.useItemOn(player, InteractionHand.MAIN_HAND, hit) != InteractionResult.PASS;
         } finally {
            player.getInventory().setSelectedSlot(previous);
            this.syncCurrentPlayItem();
         }
      }
      return this.instance.useItemOn(player, InteractionHand.MAIN_HAND, hit) != InteractionResult.PASS;
   }

   public boolean onPlayerDamageBlock(BlockPos pos, Direction facing) {
      return this.instance.continueDestroyBlock(pos, facing);
   }

   public void onStoppedUsingItem(LocalPlayer player) {
      this.instance.releaseUsingItem(player);
   }

   public boolean interactWithEntitySendPacket(LocalPlayer player, Entity target) {
      return this.instance.interact(player, target, new net.minecraft.world.phys.EntityHitResult(target), InteractionHand.MAIN_HAND) != InteractionResult.PASS;
   }

   public void curBlockDamageMP(float value) {
      try {
         DESTROY_PROGRESS_SETTER.invoke((MultiPlayerGameMode)this.instance, value);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public float curBlockDamageMP() {
      try {
         return (float)DESTROY_PROGRESS_GETTER.invoke((MultiPlayerGameMode)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public int blockHitDelay() {
      if (this.instance == null) return 0;
      try {
         return (int)DESTROY_DELAY_GETTER.invoke((MultiPlayerGameMode)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public void blockHitDelay(int value) {
      if (this.instance != null) {
         try {
            DESTROY_DELAY_SETTER.invoke((MultiPlayerGameMode)this.instance, value);
         } catch (Throwable e) {
            throw new RuntimeException(e);
         }
      }
   }

   public void attackEntity(Player player, Entity target) {
      this.instance.attack(player, target);
   }

   public float getBlockReachDistance() {
      LocalPlayer player = Minecraft.getInstance().player;
      return player == null ? 4.5F : (float)player.blockInteractionRange();
   }

   public WrapperPlayerControllerMP(MultiPlayerGameMode instance) {
      this.instance = instance;
   }

   static {
      Lookup lookup = MethodHandles.lookup();
      try {
         Method syncCurrentPlayItem = wsa.llwvm.util.MappingReflect.method(MultiPlayerGameMode.class, "ensureHasSentCarriedItem", "method_2911");
         Field destroyProgress = wsa.llwvm.util.MappingReflect.field(MultiPlayerGameMode.class, "destroyProgress", "field_3715");
         Field destroyDelay = wsa.llwvm.util.MappingReflect.field(MultiPlayerGameMode.class, "destroyDelay", "field_3716");
         syncCurrentPlayItem.setAccessible(true);
         destroyProgress.setAccessible(true);
         destroyDelay.setAccessible(true);
         SYNC_CURRENT_PLAY_ITEM_METHOD = lookup.unreflect(syncCurrentPlayItem);
         DESTROY_PROGRESS_GETTER = lookup.unreflectGetter(destroyProgress);
         DESTROY_PROGRESS_SETTER = lookup.unreflectSetter(destroyProgress);
         DESTROY_DELAY_GETTER = lookup.unreflectGetter(destroyDelay);
         DESTROY_DELAY_SETTER = lookup.unreflectSetter(destroyDelay);
      } catch (Throwable throwable) {
         throw new RuntimeException(throwable);
      }
   }
}
