package wsa.llwvm.feature.handler.impl;

import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketEvent;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import wsa.llwvm.feature.handler.AbstractHandler;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

public final class PacketHandler extends AbstractHandler {
   private final Map<Class<? extends Packet<?>>, PacketHandler.PacketData> packetDataMap = new HashMap<>();

   @SubscribeEvent
   public void onPacket(NetworkPacketEvent event) {
      if (event.getType() == NetworkPacketEvent.Type.SENDING) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ServerboundMovePlayerPacket) {
            this.packetDataMap.values().forEach(packetDatax -> {
               packetDatax.tickSinceLastSent++;
               packetDatax.hasSentThisTick = false;
            });
         } else {
            PacketHandler.PacketData packetData = this.packetDataMap
               .computeIfAbsent((Class<? extends Packet<?>>)packet.getClass(), ignored -> new PacketHandler.PacketData());
            packetData.hasSentThisTick = true;
            packetData.tickSinceLastSent = 0;
         }
      }
   }

   public PacketHandler.PacketData get(Class<? extends Packet<?>> packetClass) {
      return this.packetDataMap.computeIfAbsent(packetClass, ignored -> new PacketHandler.PacketData());
   }

   public Map<Class<? extends Packet<?>>, PacketHandler.PacketData> getPacketDataMap() {
      return this.packetDataMap;
   }

   public final class PacketData {
      private int tickSinceLastSent = Integer.MAX_VALUE;
      private boolean hasSentThisTick;

      public boolean sentOrHasSentLastTicks(int ticks) {
         return this.hasSentThisTick || this.tickSinceLastSent <= ticks;
      }

      public int getTickSinceLastSent() {
         return this.tickSinceLastSent;
      }

      public boolean isHasSentThisTick() {
         return this.hasSentThisTick;
      }

      public void setTickSinceLastSent(int tickSinceLastSent) {
         this.tickSinceLastSent = tickSinceLastSent;
      }

      public void setHasSentThisTick(boolean hasSentThisTick) {
         this.hasSentThisTick = hasSentThisTick;
      }
   }
}
