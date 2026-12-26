package wsa.llwvm.feature.handler.impl;

import wsa.llwvm.core.eventbus.event.impl.game.GameWorldChangeEvent;
import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketReceiveEvent;
import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketSendEvent;
import wsa.llwvm.core.eventbus.event.impl.player.PlayerAttackEvent;
import wsa.llwvm.core.eventbus.event.impl.player.PlayerPostUpdateEvent;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import wsa.llwvm.feature.handler.AbstractHandler;
import wsa.llwvm.util.rotation.Rotation;
import javax.vecmath.Vector3d;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import wsa.llwvm.util.Tuple;

public final class PlayerHandler extends AbstractHandler {
   private Entity lastAttackedEntity;
   private Tuple<Tuple<Vector3d, Rotation>, Boolean> lastSentPacket;
   private int onGroundTicks;
   private int offGroundTicks;
   private int clientOnGroundTicks;
   private int clientOffGroundTicks;
   private int ticksSinceLastTeleport;

   @SubscribeEvent
   public void onPostUpdate(PlayerPostUpdateEvent event) {
      this.clientOnGroundTicks = MC.player().onGround() ? this.clientOnGroundTicks + 1 : 0;
      this.clientOffGroundTicks = !MC.player().onGround() ? this.clientOffGroundTicks + 1 : 0;
   }

   @SubscribeEvent(Integer.MIN_VALUE)
   public void onPacketEvent(NetworkPacketSendEvent event) {
      if (event.getPacket() instanceof ServerboundMovePlayerPacket packet) {
         this.onGroundTicks = MC.player().onGround() ? this.onGroundTicks + 1 : 0;
         this.offGroundTicks = !MC.player().onGround() ? this.offGroundTicks + 1 : 0;
         this.ticksSinceLastTeleport++;
         Vector3d position = new Vector3d(packet.getX(MC.player().getX()), packet.getY(MC.player().getY()), packet.getZ(MC.player().getZ()));
         Rotation rotation = new Rotation(packet.getYRot(MC.player().getYRot()), packet.getXRot(MC.player().getXRot()));
         boolean onGround = packet.isOnGround();
         this.lastSentPacket = new Tuple(new Tuple(position, rotation), onGround);
      }
   }

   @SubscribeEvent(Integer.MAX_VALUE)
   public void onPacketReceive(NetworkPacketReceiveEvent event) {
      if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.ticksSinceLastTeleport = 0;
      }
   }

   @SubscribeEvent
   public void onWorldChange(GameWorldChangeEvent event) {
      this.lastAttackedEntity = null;
   }

   @SubscribeEvent
   public void onAttack(PlayerAttackEvent event) {
      this.lastAttackedEntity = event.getTarget();
   }

   public Entity getLastAttackedEntity() {
      return this.lastAttackedEntity;
   }

   public Tuple<Tuple<Vector3d, Rotation>, Boolean> getLastSentPacket() {
      return this.lastSentPacket;
   }

   public int getOnGroundTicks() {
      return this.onGroundTicks;
   }

   public int getOffGroundTicks() {
      return this.offGroundTicks;
   }

   public int getClientOnGroundTicks() {
      return this.clientOnGroundTicks;
   }

   public int getClientOffGroundTicks() {
      return this.clientOffGroundTicks;
   }

   public int getTicksSinceLastTeleport() {
      return this.ticksSinceLastTeleport;
   }
}
