package wsa.llwvm.util.other;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MathUtil {
   public static double m(double value, float places){ return Math.round(value*Math.pow(10,places))/Math.pow(10,places); }
   public static float random(double min, double max) {
      return (float)(Math.random() * (max - min) + min);
   }

   public static double roundToPlace(double value, int places) {
      return new BigDecimal(value).setScale(places, RoundingMode.HALF_UP).doubleValue();
   }

   public static double snapToStep(double value, double valueStep) {
      if (valueStep > 0.0) {
         value = valueStep * Math.round(value / valueStep);
      }

      return value;
   }

   public static double scale(double valueIn, double baseMin, double baseMax, double limitMin, double limitMax) {
      return (limitMax - limitMin) * (valueIn - baseMin) / (baseMax - baseMin) + limitMin;
   }

   public static double distance(float x, float y, float x1, float y1) {
      return Math.sqrt(Math.pow(x - x1, 2.0) + Math.pow(y - y1, 2.0));
   }

   public static double wrappedDifference(double number1, double number2) {
      // Shortest absolute angular distance. The old formula could go
      // NEGATIVE near the +-180 seam (e.g. -179 vs 179), and fixMovement's
      // "difference < closest" then picked the wrong sector - movement
      // snapped to the wrong 45-degree sector (stuck feeling + Grim
      // Simulation) whenever the fight crossed the seam.
      double diff = Math.abs(number1 - number2) % 360.0;
      return diff > 180.0 ? 360.0 - diff : diff;
   }

   public static double interpolate(double current, double old, double scale) {
      return old + (current - old) * scale;
   }
}
