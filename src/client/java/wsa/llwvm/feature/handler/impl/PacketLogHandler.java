package wsa.llwvm.feature.handler.impl;

import wsa.llwvm.core.eventbus.event.impl.game.GameWorldChangeEvent;
import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketSendEvent;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import wsa.llwvm.feature.handler.AbstractHandler;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;

public final class PacketLogHandler extends AbstractHandler {
   private static boolean hypixelKeepAlive;
   private static boolean receivedKeepAlive;

   @SubscribeEvent
   public void onWorldChangeEvent(GameWorldChangeEvent event) {
      hypixelKeepAlive = false;
      receivedKeepAlive = false;
   }

   @SubscribeEvent
   public void onPacketEvent(NetworkPacketSendEvent event) {
      if (event.getPacket() instanceof ServerboundKeepAlivePacket packet) {
         if (packet.getId() == 1 && !receivedKeepAlive) {
            hypixelKeepAlive = true;
         }

         receivedKeepAlive = true;
      }
   }

   public boolean isProbablyPacketLogging() {
      if (MC.netHandler() == null || MC.netHandler().getConnection() == null) {
         return false;
      }
      String serverIp = MC.netHandler().getConnection().getRemoteAddress().toString();
      return serverIp.contains("/127.0.0.1") || serverIp.contains("/10.") || serverIp.contains("/192.168.") || serverIp.startsWith("localhost");
   }

   public boolean isOnHypixel() {
      // 1.21.11 PlayerTabOverlay exposes no header/footer getters; identification
      // is by server address plus the keepalive-id heuristic above.
      if (MC.isSingleplayer() || MC.netHandler() == null || MC.netHandler().getConnection() == null) {
         return false;
      }
      String serverIp = MC.netHandler().getConnection().getRemoteAddress().toString().toLowerCase();
      boolean hypixelIp = serverIp.contains("/209.222.114") || serverIp.contains("/209.222.115") || serverIp.contains("hypixel");
      return !this.isProbablyPacketLogging() && hypixelIp && hypixelKeepAlive;
   }
}
