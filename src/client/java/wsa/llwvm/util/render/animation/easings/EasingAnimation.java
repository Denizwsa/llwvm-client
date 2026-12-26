package wsa.llwvm.util.render.animation.easings;

import wsa.llwvm.util.time.DeltaTime;
import net.minecraft.util.Mth;

public final class EasingAnimation {
   private BasicEasing easing = BasicEasing.LINEAR;
   private float min = 0.0F;
   private float max = -1.0F;
   private float speed = 1.0F;
   private float value = 0.0F;
   private float time = 0.0F;
   private boolean reverse = false;
   private float oldMax;

   public void update() {
      if ((!this.reverse || !(this.time > this.min)) && !(this.time > this.max)) {
         if (!this.reverse && this.time < this.max) {
            this.time = this.time + this.easing.ease(DeltaTime.getDeltaTime(), this.value, this.max, this.speed);
         }
      } else {
         this.time = this.time - this.easing.ease(DeltaTime.getDeltaTime(), this.value, this.max, this.speed);
      }

      this.time = Math.clamp(this.time, this.min, this.oldMax);
      this.value = this.time;
   }

   public float getMin() {
      return this.min;
   }

   public float getMax() {
      return this.max;
   }

   public float getSpeed() {
      return this.speed;
   }

   public float getValue() {
      return this.value;
   }

   public boolean isReverse() {
      return this.reverse;
   }

   public EasingAnimation setEasing(BasicEasing easing) {
      this.easing = easing;
      return this;
   }

   public EasingAnimation setMin(float min) {
      this.min = min;
      return this;
   }

   public EasingAnimation setMax(float max) {
      this.oldMax = max < this.oldMax ? this.max : max;
      this.max = max;
      return this;
   }

   public EasingAnimation setReverse(boolean reverse) {
      this.reverse = reverse;
      return this;
   }

   public EasingAnimation setSpeed(float speed) {
      this.speed = speed;
      return this;
   }

   public EasingAnimation setValue(float value) {
      this.value = value;
      return this;
   }
}
