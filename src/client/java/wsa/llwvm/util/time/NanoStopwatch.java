package wsa.llwvm.util.time;

public final class NanoStopwatch {
   private long lastNano = this.getCurrentNano();

   public long getCurrentNano() {
      return System.nanoTime();
   }

   public long getTimeElapsed() {
      return this.getCurrentNano() - this.lastNano;
   }

   public boolean hasReached(long nanoseconds) {
      return this.getCurrentNano() - this.lastNano >= nanoseconds;
   }

   public void reset() {
      this.lastNano = this.getCurrentNano();
   }

   public void reset(long offset) {
      this.lastNano = this.getCurrentNano() - offset;
   }
}
