package wsa.llwvm.util.packet;

import wsa.llwvm.util.IMinecraft;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;

public class PacketUtil implements IMinecraft {
   // Identity semantics, as in 1.8.9: many 1.21.11 packets are records with
   // value equality, so a HashSet would let a later *identical* packet consume
   // an earlier packet's no-event mark.
   private static final Set<Packet<?>> NO_EVENTS_PACKETS = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
   private static final Set<Packet<?>> NO_SCRIPT_PACKETS = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

   public static void sendNoEvent(Packet<?> packet) {
      NO_EVENTS_PACKETS.add(packet);
      send(packet);
   }

   public static void sendNoScript(Packet<?> packet) {
      NO_SCRIPT_PACKETS.add(packet);
      send(packet);
   }

   public static boolean skipPacket(Packet<?> packet) {
      return NO_EVENTS_PACKETS.remove(packet);
   }

   public static boolean skipScriptPacket(Packet<?> packet) {
      return NO_SCRIPT_PACKETS.remove(packet);
   }

   private static java.lang.reflect.Method predictionHandlerGetter;
   private static java.lang.reflect.Method currentSequenceMethod;
   private static boolean sequenceLookupTried;

   /**
    * Current vanilla block-prediction sequence (the value gameMode
    * stamps on use/dig packets). For forged sentinel packets that
    * must carry a valid, monotonic sequence instead of a frozen 0.
    */
   public static int currentSequence() {
      try {
         Minecraft mc = Minecraft.getInstance();
         if (mc == null || mc.level == null) {
            return 0;
         }
         if (!sequenceLookupTried) {
            sequenceLookupTried = true;
            predictionHandlerGetter = mc.level.getClass().getDeclaredMethod("getBlockStatePredictionHandler");
            predictionHandlerGetter.setAccessible(true);
         }
         if (predictionHandlerGetter == null) {
            return 0;
         }
         Object handler = predictionHandlerGetter.invoke(mc.level);
         if (handler == null) {
            return 0;
         }
         if (currentSequenceMethod == null) {
            currentSequenceMethod = handler.getClass().getMethod("currentSequence");
         }
         Object value = currentSequenceMethod.invoke(handler);
         return value instanceof Number n ? n.intValue() : 0;
      } catch (Throwable ignored) {
         return 0;
      }
   }

   /**
    * Use-item packet carrying the SILENT rotation yaw/pitch (the rotation
    * handler's next/last rotation) instead of the real camera yaw.
    * Vanilla handleUseItem snaps the server-side player rotation to the
    * packet yaw when it differs, so a real-yaw use packet (e.g. KillAura
    * autoblock at PRE_ATTACK) clobbers the silent aim right before the
    * attack packet - Grim then validates the hit against the real yaw.
    */
   public static void sendUseItemSilent(net.minecraft.world.InteractionHand hand) {
      var player = Minecraft.getInstance().player;
      if (player == null) {
         return;
      }
      float yaw = player.getYRot();
      float pitch = player.getXRot();
      sendNoEvent(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(hand, currentSequence(), yaw, pitch));
   }

   /** Plain send (packet events still fire in the Connection hook). */
   public static void send(Packet<?> packet) {
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.getConnection() != null) {
         mc.getConnection().getConnection().send(packet);
      } else if (mc != null && mc.player != null) {
         mc.player.connection.getConnection().send(packet);
      }
   }
}
