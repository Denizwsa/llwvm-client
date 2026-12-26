package wsa.llwvm;

import wsa.llwvm.feature.config.ConfigurationLoader;
import java.io.File;
import net.minecraft.client.Minecraft;

/** Small facade kept for the remaining non-GUI features (accounts, chat, discord). */
public final class WsamiawClient {
   private static final WsamiawClient INSTANCE = new WsamiawClient();

   private WsamiawClient() {
   }

   public static WsamiawClient instance() {
      return INSTANCE;
   }

   public ConfigurationLoader configurationLoader() {
      return ConfigurationLoader.getInstance();
   }

   public File clientFolder() {
      File folder = new File(Minecraft.getInstance().gameDirectory, "Wsa-cfg/wsamiaw");
      if (!folder.exists()) {
         folder.mkdirs();
      }
      return folder;
   }
}
