package wsa.llwvm.feature;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.BitSet;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/**
 * 1.21.11 replacements for 1.8.9 packet idioms that have no direct constructor.
 * Chat: 1.8.9 {@code C01PacketChatMessage} accepted a leading '/' as a command;
 * in 1.21.11 commands travel in {@code ServerboundChatCommandPacket}, plain chat
 * in the (signed) {@code ServerboundChatPacket} record. Interact: 1.8.9
 * {@code C02PacketUseEntity} exposed entity id + action enum; 1.21.11 keeps the
 * id private and encodes the action as a dispatched handler callback.
 */
public final class PacketHelper {
   private PacketHelper() {
   }

   public static Packet<?> chatOrCommand(String message) {
      if (message != null && message.startsWith("/")) {
         return new ServerboundChatCommandPacket(message.substring(1));
      }
      return new ServerboundChatPacket(message, Instant.now(), 0L, null, new LastSeenMessages.Update(0, new BitSet(), (byte)0));
   }

   /** Sends chat through the signed pipeline (sendChat) instead of a forged unsigned packet. */
   public static void sendChatOrCommand(String message, boolean noEvent) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getConnection() == null || message == null) {
         return;
      }
      if (message.startsWith("/")) {
         Packet<?> packet = new ServerboundChatCommandPacket(message.substring(1));
         if (noEvent) {
            wsa.llwvm.util.packet.PacketUtil.sendNoEvent(packet);
         } else {
            mc.getConnection().send(packet);
         }
      } else {
         mc.getConnection().sendChat(message);
      }
   }

   /**
    * Builds an attack interact packet for a raw entity id (1.8.9
    * {@code new C02PacketUseEntity(id, Action.ATTACK)}). The 1.21.11 packet only
    * exposes factories taking an {@code Entity}, so the private constructor is
    * invoked reflectively with the shared ATTACK_ACTION instance.
    */
   public static ServerboundInteractPacket attackPacket(int entityId) {
      try {
         Field actionField = wsa.llwvm.util.MappingReflect.field(ServerboundInteractPacket.class, "ATTACK_ACTION", "field_29170");
         actionField.setAccessible(true);
         Object attackAction = actionField.get(null);
         Field actionType = wsa.llwvm.util.MappingReflect.field(ServerboundInteractPacket.class, "action", "field_12871");
         java.lang.reflect.Constructor<ServerboundInteractPacket> ctor =
            ServerboundInteractPacket.class.getDeclaredConstructor(int.class, boolean.class, actionType.getType());
         ctor.setAccessible(true);
         return ctor.newInstance(entityId, false, attackAction);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   /** Shared ATTACK action instance of {@link ServerboundInteractPacket}. */
   public static Object attackAction() {
      try {
         Field actionField = wsa.llwvm.util.MappingReflect.field(ServerboundInteractPacket.class, "ATTACK_ACTION", "field_29170");
         actionField.setAccessible(true);
         return actionField.get(null);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   /** Reflective {@code InteractionAction(hand)} (packet-private class). */
   public static Object interactionAction(InteractionHand hand) {
      try {
         Class<?> type = Class.forName("net.minecraft.network.protocol.game.ServerboundInteractPacket$InteractionAction");
         java.lang.reflect.Constructor<?> ctor = type.getDeclaredConstructor(InteractionHand.class);
         ctor.setAccessible(true);
         return ctor.newInstance(hand);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   /** Reflective {@code InteractionAtLocationAction(hand, location)} (packet-private class). */
   public static Object interactionAtAction(InteractionHand hand, Vec3 location) {
      try {
         Class<?> type = Class.forName("net.minecraft.network.protocol.game.ServerboundInteractPacket$InteractionAtLocationAction");
         java.lang.reflect.Constructor<?> ctor = type.getDeclaredConstructor(InteractionHand.class, Vec3.class);
         ctor.setAccessible(true);
         return ctor.newInstance(hand, location);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   /**
    * Sets a (usually final) packet field by name, searching superclasses.
    * Reproduces the 1.8.9 packet setters ({@code setX}, {@code setSlotId}, ...)
    * that 1.21.11 packets dropped; works because packet classes are plain
    * classes in the unnamed module. Record packets are rejected by the JVM
    * here: callers must replace them instead (see ScriptPacketMutations).
    */
   public static void setPacketField(Object target, String fieldName, Object value) {
      try {
         Class<?> type = target.getClass();
         while (type != null) {
            try {
               Field field = type.getDeclaredField(fieldName);
               field.setAccessible(true);
               field.set(target, value);
               return;
            } catch (NoSuchFieldException ignored) {
               type = type.getSuperclass();
            }
         }
         throw new NoSuchFieldException(fieldName + " on " + target.getClass().getName());
      } catch (RuntimeException e) {
         throw e;
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public static int interactEntityId(ServerboundInteractPacket packet) {
      try {
         Field field = wsa.llwvm.util.MappingReflect.field(ServerboundInteractPacket.class, "entityId", "field_12870");
         field.setAccessible(true);
         return field.getInt(packet);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public static boolean isAttack(ServerboundInteractPacket packet) {
      // 26.4 splits attacks into ServerboundAttackPacket; an interact packet
      // is never an attack.
      return false;
   }

   public static boolean isInteract(ServerboundInteractPacket packet) {
      return packet != null && packet.hand() != null;
   }

   /** LWJGL2 {@code Keyboard.getKeyIndex(String)} replacement (GLFW key codes). */
   public static int keyIndex(String name) {
      if (name == null) {
         return 0;
      }
      try {
         String raw = name.trim();
         String upper = raw.toUpperCase(java.util.Locale.ROOT);
         // LWJGL2 Keyboard names differ from InputConstants translation suffixes
         // for modifiers/navigation keys (RSHIFT -> right.shift, LMENU -> left.alt,
         // RETURN -> enter, ...). Map those explicitly; single letters/digits and
         // already-translated suffixes pass through below.
         String mapped = switch (upper) {
            case "LSHIFT" -> "left.shift";
            case "RSHIFT" -> "right.shift";
            case "LCONTROL" -> "left.control";
            case "RCONTROL" -> "right.control";
            case "LMENU" -> "left.alt";
            case "RMENU" -> "right.alt";
            case "RETURN" -> "enter";
            case "CAPITAL" -> "caps.lock";
            case "BACK" -> "backspace";
            case "PRIOR" -> "page.up";
            case "NEXT" -> "page.down";
            case "EQUALS" -> "equal";
            case "NUMPADDECIMAL" -> "keypad.decimal";
            case "NUMPARENTER" -> "keypad.enter";
            default -> null;
         };
         String keyName;
         if (mapped != null) {
            keyName = "key.keyboard." + mapped;
         } else if (raw.contains(".")) {
            keyName = raw;
         } else {
            keyName = "key.keyboard." + raw.toLowerCase(java.util.Locale.ROOT);
         }
         return com.mojang.blaze3d.platform.InputConstants.getKey(keyName).getValue();
      } catch (Throwable e) {
         return 0;
      }
   }

   /** LWJGL2 {@code Keyboard.getKeyName(int)} replacement (GLFW key codes). */
   public static String keyName(int code) {
      try {
         return com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(code).getDisplayName().getString();
      } catch (Throwable e) {
         return "";
      }
   }

   public static boolean isKeyDown(int code) {
      Minecraft mc = Minecraft.getInstance();
      return mc != null && com.mojang.blaze3d.platform.InputConstants.isKeyDown(code);
   }

   /** Physical key state for a binding (1.8.9 {@code Keyboard.isKeyDown(keyBinding.getKeyCode())}). */
   public static boolean isPhysicallyDown(net.minecraft.client.KeyMapping keyBinding) {
      try {
         Field field = wsa.llwvm.util.MappingReflect.field(net.minecraft.client.KeyMapping.class, "key", "field_1655");
         field.setAccessible(true);
         com.mojang.blaze3d.platform.InputConstants.Key key = (com.mojang.blaze3d.platform.InputConstants.Key)field.get(keyBinding);
         return key != null && isKeyDown(key.getValue());
      } catch (Throwable e) {
         return keyBinding.isDown();
      }
   }

   /** 1.8.9 {@code Entity.stepHeight} field replacement (attribute in 1.21.11). */
   public static float getStepHeight(net.minecraft.world.entity.LivingEntity entity) {
      if (entity == null) {
         return 0.6F;
      }
      var instance = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT);
      return instance == null ? 0.6F : (float)instance.getBaseValue();
   }

   public static void setStepHeight(net.minecraft.world.entity.LivingEntity entity, float value) {
      if (entity == null) {
         return;
      }
      var instance = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT);
      if (instance != null) {
         instance.setBaseValue(value);
      }
   }

   public static boolean isMouseButtonDown(int button) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null) {
         return false;
      }
      if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
         return false;
      }
      return wsa.llwvm.util.mouse.MouseUtil.isLeftDown();
   }
}
