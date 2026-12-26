package wsa.llwvm.game.ui;

import java.awt.Color;
import net.minecraft.ChatFormatting;

public enum EnumTheme {
   DEFAULT("Default", new Color(233, 30, 99), new Color(156, 39, 176), ChatFormatting.DARK_PURPLE),
   SWEET("Sweet", new Color(77, 163, 255), new Color(203, 0, 255), ChatFormatting.DARK_PURPLE),
   CHERRY_BLOSSOM("Cherry Blossom", new Color(16777215), new Color(16750255), ChatFormatting.WHITE),
   CHERRY("Cherry", new Color(251, 211, 233), new Color(187, 55, 125), ChatFormatting.WHITE),
   AUBERGINE("Aubergine", new Color(170, 7, 107), new Color(97, 4, 95), ChatFormatting.DARK_PURPLE),
   HYPER("Hyper", new Color(236, 110, 173), new Color(52, 148, 230), ChatFormatting.AQUA),
   SUNDAE("Sundae", new Color(206, 74, 126), new Color(122, 44, 77), ChatFormatting.LIGHT_PURPLE),
   WATER("Water", new Color(12, 232, 199), new Color(12, 163, 232), ChatFormatting.AQUA),
   AQUA("Aqua", new Color(185, 250, 255), new Color(79, 199, 200), ChatFormatting.AQUA),
   SATIN("Satin", new Color(215, 60, 67), new Color(140, 23, 39), ChatFormatting.RED),
   HALOGEN("Halogen", new Color(255, 65, 108), new Color(255, 75, 43), ChatFormatting.RED),
   MAGIC("Magic", new Color(142, 45, 226), new Color(74, 0, 224), ChatFormatting.BLUE),
   SUBLIME_VIVID("Sublime Vivid", new Color(16533099), new Color(4153083), ChatFormatting.LIGHT_PURPLE),
   ORANGE_FUN("Orange Fun", new Color(16234291), new Color(16534042), ChatFormatting.YELLOW),
   EVENING_SUNSHINE("Amin", new Color(9317858), new Color(4849888), ChatFormatting.DARK_BLUE),
   ELECTRIC_VIOLET("Electric Violet", new Color(4683494), new Color(9327849), ChatFormatting.DARK_PURPLE),
   RAINBOW_BLUE("Rainbow Blue", new Color(62048), new Color(357862), ChatFormatting.GREEN),
   SMOKE("Smoke", new Color(25, 60, 224), new Color(70, 22, 156), ChatFormatting.DARK_PURPLE),
   BLUE("Blue", new Color(2970879), new Color(589943), ChatFormatting.DARK_BLUE),
   VIOLET("Violet", new Color(11439871), new Color(7814655), ChatFormatting.DARK_PURPLE),
   FIFTY_SHADES_OF_NIGGER("50 SHADES OF NIGGER", new Color(8336128), new Color(2494208), ChatFormatting.DARK_RED),
   SKY("Sky", new Color(10730989), new Color(6918599), ChatFormatting.BLUE),
   TESTICULAR_CANCER("Testicular Cancer", new Color(12967928), new Color(4871586), ChatFormatting.BLUE),
   SEA("Sea", new Color(65535), new Color(38143), ChatFormatting.BLUE),
   GREEN("Green", new Color(51489), new Color(32526), ChatFormatting.GREEN),
   NINE_ELEVEN("9/11", new Color(16753920), new Color(16766720), ChatFormatting.YELLOW),
   PINK_FAGGOTS("Pink Faggots", new Color(16758725), new Color(16738951), ChatFormatting.LIGHT_PURPLE),
   SPIDERMAN("Spiderman", new Color(23749), new Color(12910592), ChatFormatting.DARK_BLUE),
   CYAN("Cyan", new Color(6946795), new Color(3965047), ChatFormatting.BLUE),
   HALLOWEEN("Why's your dick inside of a pumpkin!?", new Color(15425826), new Color(4398162), ChatFormatting.GOLD),
   BABY_BLUE("Baby Blue", new Color(16777215), new Color(9031664), ChatFormatting.BLUE),
   AURORA("Aurora", new Color(7071096), new Color(4073812), ChatFormatting.DARK_PURPLE),
   EMO("Emo", new Color(16777215), new Color(4013373), ChatFormatting.DARK_GRAY),
   PINK_VALLEY("Pink Valley", new Color(15229405), new Color(6176878), ChatFormatting.LIGHT_PURPLE),
   PINK_FIRE("Pink Fire", new Color(14030022), new Color(12983581), ChatFormatting.LIGHT_PURPLE),
   PURPLE_MIST("Purple Mist", new Color(9862070), new Color(2494048), ChatFormatting.DARK_PURPLE),
   SKIBIDI_TOILET("Skibidi Toilet", new Color(207, 216, 220), new Color(255, 204, 0), ChatFormatting.WHITE),
   JAMES_FAPPERTON("James Fapperton", new Color(16738740), new Color(5834587), ChatFormatting.LIGHT_PURPLE),
   MINT("Mint", new Color(15990777), new Color(10026904), ChatFormatting.GREEN),
   CHRISTMAS_METH("Christmas Meth", new Color(9301247), new Color(11357794), ChatFormatting.AQUA),
   MALWAREBYTES_BLUE("Malwarebytes Blue", new Color(2241379), new Color(868044), ChatFormatting.BLUE),
   MIDNIGHT("Midnight", new Color(28, 42, 84), new Color(96, 66, 184), ChatFormatting.DARK_BLUE),
   EMBER("Ember", new Color(214, 74, 32), new Color(140, 22, 28), ChatFormatting.GOLD),
   FOREST("Forest", new Color(38, 110, 74), new Color(18, 84, 96), ChatFormatting.DARK_GREEN),
   LAVENDER("Lavender", new Color(176, 148, 255), new Color(112, 88, 196), ChatFormatting.LIGHT_PURPLE),
   COPPER("Copper", new Color(196, 118, 68), new Color(122, 68, 40), ChatFormatting.GOLD),
   GLACIER("Glacier", new Color(150, 220, 255), new Color(52, 122, 172), ChatFormatting.AQUA),
   SAKURA_NIGHT("Sakura Night", new Color(198, 72, 132), new Color(74, 34, 88), ChatFormatting.DARK_PURPLE),
   NEON_LIME("Neon Lime", new Color(174, 255, 64), new Color(32, 156, 96), ChatFormatting.GREEN);

   private final String themeName;
   private final Color mainColor;
   private final Color secondColor;
   private final ChatFormatting chatFormatting;

   EnumTheme(String themeName, Color mainColor, Color secondColor, ChatFormatting chatFormatting) {
      this.themeName = themeName;
      this.mainColor = mainColor;
      this.secondColor = secondColor;
      this.chatFormatting = chatFormatting;
   }

   public String getThemeName() {
      return this.themeName;
   }

   public Color getMainColor() {
      return this.mainColor;
   }

   public Color getSecondColor() {
      return this.secondColor;
   }

   public ChatFormatting getChatFormatting() {
      return this.chatFormatting;
   }
}
