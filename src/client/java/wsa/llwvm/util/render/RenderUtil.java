package wsa.llwvm.util.render;

/** Small text helpers used by the ported Wsamiaw GUI. */
public final class RenderUtil {
   private RenderUtil() {
   }

   /** Strips section-sign formatting codes from a display name. */
   public static String legacyText(String text) {
      return text == null ? "" : text.replaceAll("§[0-9a-fk-orA-FK-OR]", "");
   }

   public static String legacyText(net.minecraft.network.chat.Component text) {
      return text == null ? "" : legacyText(text.getString());
   }
}
