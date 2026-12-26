package wsa.llwvm.util.mouse;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;

public class MouseUtil {
   private static final int MOUSEEVENT_PRESS = 1;
   private static final int MOUSEEVENT_RELEASE = 0;
   private static volatile boolean leftDown;

   /** True while the left mouse button is held. Tracked from screen
    *  mouse events (MouseUtil.noteLeftDown): polling SDL directly here
    *  segfaulted in libSDL3 on this backend. */
   public static boolean isLeftDown() {
      return leftDown;
   }

   public static void noteLeftDown(boolean down) {
      leftDown = down;
   }

   public static boolean hover(double x, double y, int mouseX, int mouseY, double width, double height) {
      return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
   }

   /**
    * Synthesizes a mouse press+release through {@link MouseHandler}'s button
    * callback (the LWJGL2 event-buffer hack has no equivalent on
    * LWJGL3/GLFW). Best-effort via reflection; failures are ignored.
    */
   public static void pressMouseButton(int mouseButton) {
      try {
         Minecraft mc = Minecraft.getInstance();
         if (mc == null || mc.mouseHandler == null) {
            return;
         }
         MouseHandler handler = mc.mouseHandler;
         Method onButton = MouseHandler.class.getDeclaredMethod("onButton", long.class, MouseButtonInfo.class, int.class);
         onButton.setAccessible(true);
         MouseButtonInfo info = new MouseButtonInfo(mouseButton, 0);
         long windowHandle = mc.getWindow().handle();
         onButton.invoke(handler, windowHandle, info, MOUSEEVENT_PRESS);
         onButton.invoke(handler, windowHandle, info, MOUSEEVENT_RELEASE);
      } catch (Throwable ignored) {
      }
   }

   public static class MouseAction {
      private final byte button;
      private final byte action;
      private final int cursorX;
      private final int cursorY;
      private final int wheel;
      private final long nanoTime;

      public MouseAction(byte button, byte action, int cursorX, int cursorY, int wheel, long nanoTime) {
         this.button = button;
         this.action = action;
         this.cursorX = cursorX;
         this.cursorY = cursorY;
         this.wheel = wheel;
         this.nanoTime = nanoTime;
      }

      public static MouseUtil.MouseAction readFromBuffer(ByteBuffer buff) {
         return new MouseUtil.MouseAction(buff.get(), buff.get(), buff.getInt(), buff.getInt(), buff.getInt(), buff.getLong());
      }

      public byte getButton() {
         return this.button;
      }

      public byte getAction() {
         return this.action;
      }

      public int getCursorX() {
         return this.cursorX;
      }

      public int getCursorY() {
         return this.cursorY;
      }

      public int getWheel() {
         return this.wheel;
      }

      public long getNanoTime() {
         return this.nanoTime;
      }
   }
}
