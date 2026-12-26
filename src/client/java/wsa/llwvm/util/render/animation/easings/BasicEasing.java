package wsa.llwvm.util.render.animation.easings;

public interface BasicEasing {
   BasicEasing LINEAR = (delta, value, max, speed) -> delta * (0.001F * speed);
   BasicEasing CUBIC = (delta, value, max, speed) -> delta * (0.001F * speed) * (Math.abs(max - value) / 50.0F);

   float ease(float var1, float var2, float var3, float var4);
}
