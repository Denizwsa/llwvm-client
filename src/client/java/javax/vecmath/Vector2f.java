package javax.vecmath;

/** Minimal stand-in for the removed javax.vecmath dependency (26.4 dropped it). */
public class Vector2f {
   public float x;
   public float y;

   public Vector2f() {
   }

   public Vector2f(float x, float y) {
      this.x = x;
      this.y = y;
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

   public void set(float x, float y) {
      this.x = x;
      this.y = y;
   }
}
