package wsa.llwvm.util;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import net.minecraft.client.Minecraft;

/**
 * Temporary combat/scaffold diagnostics (requested for debugging Grim
 * flags). Every important packet and module decision goes into a rolling
 * ring buffer AND the log file; when a Grim flag message arrives the whole
 * ring is dumped so one run shows exactly what preceded the flag.
 * Remove once the flags are fixed.
 */
public final class DebugLog {
   private static final int RING_SIZE = 60;
   private static final ArrayDeque<String> RING = new ArrayDeque<>();
   private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss.SSS");
   private static PrintWriter writer;
   private static boolean openFailed;

   private DebugLog() {
   }

   public static synchronized void log(String tag, String message) {
      String line = TIME.format(new Date()) + " " + tag + " " + message;
      RING.addLast(line);
      while (RING.size() > RING_SIZE) {
         RING.removeFirst();
      }
      write(line);
   }

   /** Writes the ring buffer out - called when the server reports a flag. */
   public static synchronized void dump(String reason) {
      write("========== DUMP (" + reason + ") ==========");
      for (String line : RING) {
         write("  " + line);
      }
      write("========== END DUMP ==========");
   }

   private static void write(String line) {
      if (openFailed) {
         return;
      }
      try {
         if (writer == null) {
            File file = new File(Minecraft.getInstance().gameDirectory, "logs/wsamiaw-combat.log");
            file.getParentFile().mkdirs();
            writer = new PrintWriter(new FileWriter(file, false), true);
         }
         writer.println(line);
      } catch (Throwable t) {
         openFailed = true;
      }
   }

   private static String tick() {
      try {
         var player = Minecraft.getInstance().player;
         return player == null ? "t?" : "t" + player.tickCount;
      } catch (Throwable t) {
         return "t?";
      }
   }

   /** Outgoing packets worth correlating with flags. */
   public static void sent(Object packet) {
      try {
         String tag = tick() + " SEND";
         if (packet instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket move) {
            StringBuilder sb = new StringBuilder(move.getClass().getSimpleName());
            if (move.hasPosition()) {
               sb.append(String.format(java.util.Locale.ROOT, " pos=(%.3f,%.3f,%.3f)",
                  move.getX(0), move.getY(0), move.getZ(0)));
            }
            if (move.hasRotation()) {
               sb.append(String.format(java.util.Locale.ROOT, " rot=(%.1f,%.1f)", move.getYRot(0), move.getXRot(0)));
            }
            sb.append(" ground=").append(move.isOnGround()).append(" hcoll=").append(move.horizontalCollision());
            log(tag, sb.toString());
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundInteractPacket interact) {
            log(tag, "Interact attack=" + wsa.llwvm.feature.PacketHelper.isAttack(interact));
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemOnPacket use) {
            log(tag, "UseItemOn pos=" + use.hitResult().getBlockPos() + " face=" + use.hitResult().getDirection() + " seq=" + use.sequence());
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundPunchPacket) {
            log(tag, "Swing");
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket command) {
            log(tag, "Action " + command.getAction());
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket carried) {
            log(tag, "Carried " + carried.getSlot());
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundContainerClickPacket click) {
            log(tag, "Click id=" + click.containerId() + " state=" + click.stateId() + " slot=" + click.slotNum() + " btn=" + click.buttonNum() + " type=" + click.containerInput());
         }
      } catch (Throwable ignored) {
      }
   }

   /** Incoming packets; flags and setbacks dump the ring. */
   public static void received(Object packet) {
      try {
         String tag = tick() + " RECV";
         if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) {
            String message = chat.content().getString();
            if (message.contains("Grim") || message.toLowerCase(java.util.Locale.ROOT).contains("failed")) {
               log(tag, "FLAG CHAT: " + message);
               dump(message);
            }
         } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket position) {
            log(tag, "Setback/teleport pos=" + position.change().position() + " rot=" + position.change().yRot() + "/" + position.change().xRot());
         } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket content) {
            log(tag, "ContainerContent id=" + content.containerId() + " state=" + content.stateId());
         } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket slot) {
            log(tag, "ContainerSlot id=" + slot.getContainerId() + " slot=" + slot.getSlot() + " state=" + slot.getStateId());
         }
      } catch (Throwable ignored) {
      }
   }
}
