package wsa.llwvm.core.eventbus.exceptions;

public final class AlreadySubscribedException extends RuntimeException {
   public AlreadySubscribedException(Object subscriber) {
      super("Subscriber " + subscriber.getClass() + " is already subscribed.");
   }
}
