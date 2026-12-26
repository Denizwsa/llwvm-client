package wsa.llwvm.feature;

import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import java.lang.reflect.Field;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import sun.misc.Unsafe;

/**
 * 1.21.11 replacement for the 1.8.9 {@code Timer.timerSpeed} field.
 * {@code DeltaTracker.Timer} derives elapsed ticks from a
 * {@code targetMsptProvider}; dividing the provider result by the desired
 * speed reproduces timerSpeed semantics (speed &gt; 1 = faster ticks).
 *
 * <p>The provider field is {@code final} in 1.21.11 and Java 25 blocks the
 * classic Field.modifiers strip, so the write goes through Unsafe (the
 * field offset is resolved once and cached). If even that fails, we fall
 * back to the level TickRateManager, which can only slow the game down —
 * timer>1 effects then silently do nothing (the old behaviour).
 */
public final class TimerHelper {
   private static float speed = 1.0F;
   private static FloatUnaryOperator originalProvider;
   private static boolean reflectionFailed;
   private static Unsafe unsafe;
   private static Field providerField;
   private static long providerOffset = -1L;

   private TimerHelper() {
   }

   public static float getTimerSpeed() {
      return speed;
   }

   private static boolean ensureUnsafe() {
      if (unsafe != null) {
         return true;
      }
      try {
         Field f = Unsafe.class.getDeclaredField("theUnsafe");
         f.setAccessible(true);
         unsafe = (Unsafe) f.get(null);
         providerField = wsa.llwvm.util.MappingReflect.field(DeltaTracker.Timer.class, "targetMsptProvider", "field_51965");
         providerOffset = unsafe.objectFieldOffset(providerField);
         return true;
      } catch (Throwable e) {
         reflectionFailed = true;
         return false;
      }
   }

   public static void setTimerSpeed(float newSpeed) {
      // TEMP DIAGNOSTIC (combat log): who changes the timer and to what.
      if (newSpeed != speed) {
         String caller = "?";
         try {
            StackWalker walker = StackWalker.getInstance();
            caller = walker.walk(frames -> frames
               .map(StackWalker.StackFrame::getClassName)
               .filter(name -> name.startsWith("wsa.llwvm") && !name.startsWith("wsa.llwvm.feature.TimerHelper"))
               .findFirst().orElse("?"));
         } catch (Throwable ignored) {
         }
         wsa.llwvm.util.DebugLog.log("TIMER", speed + " -> " + newSpeed + " by " + caller);
      }
      speed = newSpeed;
      Minecraft mc = Minecraft.getInstance();
      if (mc == null) {
         return;
      }
      DeltaTracker tracker = mc.getDeltaTracker();
      if (!(tracker instanceof DeltaTracker.Timer timer)) {
         return;
      }
      if (!reflectionFailed && ensureUnsafe()) {
         try {
            if (originalProvider == null) {
               originalProvider = (FloatUnaryOperator) unsafe.getObject(timer, providerOffset);
               if (originalProvider == null) {
                  throw new IllegalStateException("provider null");
               }
            }
            final FloatUnaryOperator base = originalProvider;
            final float s = newSpeed;
            FloatUnaryOperator replacement = s == 1.0F ? base : ms -> base.apply(ms) / s;
            unsafe.putObject(timer, providerOffset, replacement);
            return;
         } catch (Throwable e) {
            reflectionFailed = true;
         }
      }
      if (mc.level != null) {
         mc.level.tickRateManager().setTickRate(20.0F / Math.max(newSpeed, 0.01F));
      }
   }

   public static float renderPartialTicks() {
      return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
   }
}
