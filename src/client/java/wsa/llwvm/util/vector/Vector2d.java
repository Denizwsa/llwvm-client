package wsa.llwvm.util.vector;


public final class Vector2d {
    public double x;
    public double y;

    public Vector2d() {
    }

    public Vector2d(double var1, double var3) {
        this.x = var1;
        this.y = var3;
    }

    public Vector2d offset(double var1, double var3) {
        return new Vector2d(this.x + var1, this.y + var3);
    }

    public Vector2d offset(Vector2d vector2d) {
        return this.offset(vector2d.x, vector2d.y);
    }

    public double getX() {
        return this.x;
    }

    public double getY() {
        return this.y;
    }

    public void setX(double var1) {
        this.x = var1;
    }

    public void setY(double var1) {
        this.y = var1;
    }
}
