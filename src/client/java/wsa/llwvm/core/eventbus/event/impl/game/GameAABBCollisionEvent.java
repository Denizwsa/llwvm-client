package wsa.llwvm.core.eventbus.event.impl.game;

import wsa.llwvm.core.eventbus.event.AbstractCancellableEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

public final class GameAABBCollisionEvent extends AbstractCancellableEvent {
   private final Block block;
   private final BlockPos position;
   private AABB boundingBox;

   public GameAABBCollisionEvent(Block block, BlockPos position, AABB boundingBox) {
      this.block = block;
      this.position = position;
      this.boundingBox = boundingBox;
   }

   public Block getBlock() {
      return this.block;
   }

   public BlockPos getPosition() {
      return this.position;
   }

   public AABB getBoundingBox() {
      return this.boundingBox;
   }

   public void setBoundingBox(AABB boundingBox) {
      this.boundingBox = boundingBox;
   }
}
