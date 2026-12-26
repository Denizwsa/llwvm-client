package wsa.llwvm.feature.handler.impl;

import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketReceiveEvent;
import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketSendEvent;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import wsa.llwvm.feature.handler.AbstractHandler;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;

public final class ItemSpoofHandler extends AbstractHandler {
   private int spoofedSlot;
   private int ticksNoSpoof;
   private boolean spoofing;
   private boolean skipPacket;

   public void spoof(int slot) {
      if ((!this.spoofing || this.spoofedSlot != slot) && (this.spoofing || MC.player().getInventory().getSelectedSlot() != slot)) {
         this.spoofedSlot = slot;
         this.spoofing = true;
         this.sync();
      }
   }

   public void reset() {
      if (this.spoofing) {
         this.spoofing = false;
         if (MC.player().getInventory().getSelectedSlot() != this.spoofedSlot) {
            this.skipPacket = true;
            MC.netHandler().send(new ServerboundSetCarriedItemPacket(MC.player().getInventory().getSelectedSlot()));
            this.skipPacket = false;
            MC.playerController().setCurrentPlayerItem(MC.player().getInventory().getSelectedSlot());
            this.spoofedSlot = 0;
            this.ticksNoSpoof = 0;
         }
      }
   }

   private void sync() {
      this.skipPacket = true;
      MC.netHandler().send(new ServerboundSetCarriedItemPacket(this.spoofedSlot));
      this.skipPacket = false;
   }

   @SubscribeEvent
   public void onReceivePacket(NetworkPacketReceiveEvent event) {
      if (event.getPacket() instanceof ClientboundSetHeldSlotPacket packet) {
         this.spoofedSlot = packet.slot();
         this.spoofing = false;
      }
   }

   @SubscribeEvent
   public void onSendingPacket(NetworkPacketSendEvent event) {
      if (event.getPacket() instanceof ServerboundSetCarriedItemPacket && this.spoofing && !this.skipPacket) {
         event.cancel();
      }

      if (event.getPacket() instanceof ServerboundMovePlayerPacket) {
         this.ticksNoSpoof++;
         if (this.spoofing) {
            this.ticksNoSpoof = 0;
         }
      }
   }

   public int getSpoofedSlot() {
      return this.spoofedSlot;
   }

   public int getTicksNoSpoof() {
      return this.ticksNoSpoof;
   }

   public boolean isSpoofing() {
      return this.spoofing;
   }

   public boolean isSkipPacket() {
      return this.skipPacket;
   }

   public void setTicksNoSpoof(int ticksNoSpoof) {
      this.ticksNoSpoof = ticksNoSpoof;
   }
}
