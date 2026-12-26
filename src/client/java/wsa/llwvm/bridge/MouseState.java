package wsa.llwvm.bridge;

/** Last known scaled mouse position (26.4's MouseHandler keeps it private). */
public final class MouseState {
   public static volatile double x;
   public static volatile double y;

   private MouseState() {
   }
}
