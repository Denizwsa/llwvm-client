package wsa.llwvm.util.render.animation;

public final class Translate {
   private float x;
   private float y;
   private long lastMS;

   public Translate(float x, float y) {
      this.x = x;
      this.y = y;
      this.lastMS = System.currentTimeMillis();
   }

   public void interpolate(float targetX, float targetY, double speed) {
      long currentMS = System.currentTimeMillis();
      long delta = currentMS - this.lastMS;
      this.lastMS = currentMS;
      double deltaX = 0.0;
      double deltaY = 0.0;
      if (speed != 0.0) {
         deltaX = Math.abs(targetX - this.x) * 0.35F / (10.0 / speed);
         deltaY = Math.abs(targetY - this.y) * 0.35F / (10.0 / speed);
      }

      this.x = calculateCompensation(targetX, this.x, delta, deltaX);
      this.y = calculateCompensation(targetY, this.y, delta, deltaY);
   }

   public float getX() {
      return this.x;
   }

   public void setX(float x) {
      this.x = x;
   }

   public float getY() {
      return this.y;
   }

   public void setY(float y) {
      this.y = y;
   }

   public static float calculateCompensation(float target, float current, long delta, double speed) {
      float diff = current - target;
      if (delta < 1L) {
         delta = 1L;
      }

      if (delta > 1000L) {
         delta = 16L;
      }

      double v = Math.max(speed * delta / 16.666666666666668, 0.5);
      if (diff > speed) {
         current = (float)(current - v);
         if (current < target) {
            current = target;
         }
      } else if (diff < -speed) {
         current = (float)(current + v);
         if (current > target) {
            current = target;
         }
      } else {
         current = target;
      }

      return current;
   }
}
