package wsa.llwvm.feature.handler.impl;

import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketReceiveEvent;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import wsa.llwvm.feature.handler.AbstractHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;

public final class ResourcePackSpoofHandler extends AbstractHandler {
   @SubscribeEvent
   public void onReceivePacket(NetworkPacketReceiveEvent event) {
      try {
         if (!(event.getPacket() instanceof ClientboundResourcePackPushPacket packet)) {
            return;
         }

         Minecraft mc = Minecraft.getInstance();
         if (mc == null || mc.getConnection() == null) {
            return;
         }
         ClientPacketListener netHandler = mc.getConnection();
         if (netHandler == null) {
            return;
         }

         event.cancel();
         netHandler.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
         netHandler.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
      } catch (Throwable ignored) {
         // a malformed or translated packet must never crash the client
      }
   }
}
