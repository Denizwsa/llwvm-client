package wsa.llwvm.core.eventbus.handler;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import wsa.llwvm.core.eventbus.interfaces.IInvoker;

public final class LambdaHandler {
   private final IInvoker listener;
   private final Object subscriber;
   private final int priority;

   public LambdaHandler(IInvoker listener, Object subscriber, int priority) {
      this.listener = listener;
      this.subscriber = subscriber;
      this.priority = priority;
   }

   public void invoke(AbstractEvent event) {
      this.listener.invoke(event);
   }

   public boolean isSubscriber(Object subscriber) {
      return this.subscriber.equals(subscriber);
   }

   public int getPriority() {
      return this.priority;
   }
}
