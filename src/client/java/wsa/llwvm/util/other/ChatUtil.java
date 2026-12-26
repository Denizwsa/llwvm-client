package wsa.llwvm.util.other;

import wsa.llwvm.WsamiawClient;
import wsa.llwvm.util.IMinecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

public final class ChatUtil implements IMinecraft {
   private static final String WATERMARK = "Wsamiaw §8»§7 ";

   public static void addChatMessage(String text, boolean watermark) {
      String color = String.valueOf(WsamiawClient.instance().configurationLoader().getTheme().getChatFormatting());
      printToPlayer((watermark ? color + "Wsamiaw §8»§7 " : "") + text);
   }

   public static void print(String text) {
      String color = String.valueOf(WsamiawClient.instance().configurationLoader().getTheme().getChatFormatting());
      printToPlayer(color + "Wsamiaw §8»§7 " + text);
   }

   public static void print(String watermarkName, String message) {
      Object color = WsamiawClient.instance().configurationLoader().getTheme().getChatFormatting();
      printToPlayer(color + watermarkName + " §8»§7 " + message);
   }

   public static void debugPrint(String text) {
      printToPlayer(text);
   }

   private static void printToPlayer(String text) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer player = mc == null ? null : mc.player;
      if (player != null) {
         Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(text));
      }
   }
}
