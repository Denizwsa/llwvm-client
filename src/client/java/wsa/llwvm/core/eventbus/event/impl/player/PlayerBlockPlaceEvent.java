package wsa.llwvm.core.eventbus.event.impl.player;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class PlayerBlockPlaceEvent extends AbstractEvent {
   private final LocalPlayer player;
   private final BlockPos position;
   private final Direction facing;

   public PlayerBlockPlaceEvent(LocalPlayer player, BlockPos position, Direction facing) {
      this.player = player;
      this.position = position;
      this.facing = facing;
   }

   public LocalPlayer getPlayer() {
      return this.player;
   }

   public BlockPos getPosition() {
      return this.position;
   }

   public Direction getFacing() {
      return this.facing;
   }
}
