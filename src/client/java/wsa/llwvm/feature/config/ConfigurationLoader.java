package wsa.llwvm.feature.config;

import wsa.llwvm.game.ui.EnumTheme;

/** Small theme store shared by chat formatting, the Alt Manager and the UI. */
public final class ConfigurationLoader {
   private static final ConfigurationLoader INSTANCE = new ConfigurationLoader();

   private EnumTheme theme = EnumTheme.values()[0];

   private ConfigurationLoader() {
   }

   public static ConfigurationLoader getInstance() {
      return INSTANCE;
   }

   public EnumTheme getTheme() {
      return this.theme;
   }

   public void setTheme(EnumTheme theme) {
      if (theme != null) {
         this.theme = theme;
      }
   }

   public void saveDefaultConfiguration() {
   }

   public void loadConfiguration() {
   }

   public void saveConfiguration() {
   }
}
