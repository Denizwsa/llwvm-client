package wsa.llwvm.feature.handler.impl;

import wsa.llwvm.core.eventbus.event.impl.network.NetworkPacketEvent;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import wsa.llwvm.feature.handler.AbstractHandler;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

public final class BlinkHandler extends AbstractHandler {
   private final Deque<Packet<?>> clientPackets = new ConcurrentLinkedDeque<>();
   private final Deque<Packet<?>> serverPackets = new ConcurrentLinkedDeque<>();
   private final Set<Class<?>> exemptedPackets = new HashSet<>();
   private BlinkHandler.BlinkPacketType blinkPacketType = BlinkHandler.BlinkPacketType.CLIENT_ONLY;
   private int blinkingTicks;
   private boolean blinking;

   @SubscribeEvent(-10000)
   public void onPacketEvent(NetworkPacketEvent event) {
      if (MC.world() != null && MC.player() != null && MC.player().tickCount >= 10 && !MC.isSingleplayer()) {
         if (this.blinking && !event.isCancelled() && !this.exemptedPackets.contains(event.getPacket().getClass())) {
            if (!this.clientPackets.contains(event.getPacket()) && !this.serverPackets.contains(event.getPacket())) {
               if (event.getType() == NetworkPacketEvent.Type.SENDING
                  && (
                     this.blinkPacketType == BlinkHandler.BlinkPacketType.CLIENT_ONLY || this.blinkPacketType == BlinkHandler.BlinkPacketType.CLIENT_AND_SERVER
                  )) {
                  this.clientPackets.add(event.getPacket());
                  event.cancel();
               }

               if (event.getType() == NetworkPacketEvent.Type.RECEIVING
                  && (
                     this.blinkPacketType == BlinkHandler.BlinkPacketType.SERVER_ONLY || this.blinkPacketType == BlinkHandler.BlinkPacketType.CLIENT_AND_SERVER
                  )) {
                  this.serverPackets.add(event.getPacket());
                  event.cancel();
               }

               if (event.getPacket() instanceof ServerboundMovePlayerPacket) {
                  this.blinkingTicks++;
               }
            }
         }
      } else {
         this.clientPackets.clear();
         this.serverPackets.clear();
         this.blinking = false;
      }
   }

   public void blink() {
      this.blinking = true;
   }

   public void releasePackets() {
      for (Packet<?> clientPacket : this.clientPackets) {
         MC.netHandler().send(clientPacket);
      }

      if (!this.serverPackets.isEmpty()) {
         java.util.List<Packet<?>> snapshot = new java.util.ArrayList<>(this.serverPackets);
         Minecraft.getInstance().execute(() -> {
            for (Packet<?> serverPacket : snapshot) {
               ((Packet)serverPacket).handle(MC.netHandler());
            }
         });
      }

      this.clientPackets.clear();
      this.serverPackets.clear();
      this.blinkingTicks = 0;
      this.blinking = false;
   }

   public void clearPackets() {
      this.clientPackets.clear();
      this.serverPackets.clear();
      this.blinking = false;
   }

   public void setExemptedPackets(Class<?>... packets) {
      this.exemptedPackets.clear();
      this.exemptedPackets.addAll(Arrays.asList(packets));
      this.exemptedPackets.add(ServerboundChatPacket.class);
      this.exemptedPackets.add(ServerboundChatCommandPacket.class);
   }

   public void setBlinkPacketType(BlinkHandler.BlinkPacketType blinkPacketType) {
      this.blinkPacketType = blinkPacketType;
   }

   public Deque<Packet<?>> getClientPackets() {
      return this.clientPackets;
   }

   public int getBlinkingTicks() {
      return this.blinkingTicks;
   }

   public boolean isBlinking() {
      return this.blinking;
   }

   public enum BlinkPacketType {
      CLIENT_ONLY,
      SERVER_ONLY,
      CLIENT_AND_SERVER;
   }
}
