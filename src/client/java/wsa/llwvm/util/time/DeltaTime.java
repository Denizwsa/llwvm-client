package wsa.llwvm.util.time;

public final class DeltaTime {
   private static int deltaTime;
   private static float seconds;
   private static long lastNanos;

   public static int getDeltaTime() {
      return deltaTime;
   }

   public static void setDeltaTime(int deltaTime) {
      DeltaTime.deltaTime = deltaTime;
      long now = System.nanoTime();
      if (lastNanos == 0L) {
         lastNanos = now;
         return;
      }

      float elapsed = (float)(now - lastNanos) / 1.0E9F;
      // Minecraft 1.21.11 runs the client tick up to 10 times per frame to catch
      // up to 20 tps, so most calls measure microseconds. Only advance the clock
      // on a real elapsed slice, otherwise every animation stays at 0.
      if (elapsed >= 0.001F) {
         seconds = elapsed;
         lastNanos = now;
      }
   }

   public static float getSeconds() {
      return seconds;
   }
}
