package javax.vecmath;

/** Minimal stand-in for the removed javax.vecmath dependency (26.4 dropped it). */
public class Vector3d {
   public double x;
   public double y;
   public double z;

   public Vector3d() {
   }

   public Vector3d(double x, double y, double z) {
      this.x = x;
      this.y = y;
      this.z = z;
   }

   public double getX() { return this.x; }
   public double getY() { return this.y; }
   public double getZ() { return this.z; }
   public void setX(double x) { this.x = x; }
   public void setY(double y) { this.y = y; }
   public void setZ(double z) { this.z = z; }
   public void set(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
}
