package wsa.llwvm.util.time;

public final class Stopwatch {
   private long lastMS = this.getCurrentMS();

   public long getCurrentMS() {
      return System.nanoTime() / 1000000L;
   }

   public long getTimeElapsed() {
      return this.getCurrentMS() - this.lastMS;
   }

   public boolean hasReached(long milliseconds) {
      return this.getCurrentMS() - this.lastMS >= milliseconds;
   }

   public boolean hasReached(long ms, boolean reset) {
      if (reset && this.getCurrentMS() - this.lastMS >= ms) {
         this.reset();
         return true;
      } else {
         return this.getCurrentMS() - this.lastMS >= ms;
      }
   }

   public void reset() {
      this.lastMS = this.getCurrentMS();
   }

   public void reset(long offset) {
      this.lastMS = this.getCurrentMS() - offset;
   }
}
