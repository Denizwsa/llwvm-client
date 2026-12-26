package wsa.llwvm.core.eventbus;

import wsa.llwvm.core.eventbus.event.AbstractEvent;
import wsa.llwvm.core.eventbus.exceptions.AlreadySubscribedException;
import wsa.llwvm.core.eventbus.handler.LambdaHandler;
import wsa.llwvm.core.eventbus.interfaces.IInvoker;
import wsa.llwvm.core.eventbus.interfaces.SubscribeEvent;
import java.lang.invoke.CallSite;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MethodHandles.Lookup;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class EventBus {
   private final Map<Type, List<LambdaHandler>> listeners = new ConcurrentHashMap<>();
   private final Set<Object> subscribers = ConcurrentHashMap.newKeySet();
   private final Lookup lookup = MethodHandles.lookup();

   public void publishEvent(AbstractEvent event) {
      List<LambdaHandler> listeners = this.listeners.get(event.getClass());
      if (listeners != null) {
         listeners.forEach(handler -> handler.invoke(event));
      }
   }

   public void subscribe(Object subscriber) {
      if (this.subscribers.contains(subscriber)) {
         throw new AlreadySubscribedException(subscriber);
      }

      this.subscribers.add(subscriber);
      Class<?> subscriberClass = subscriber.getClass();
      Arrays.stream(subscriberClass.getDeclaredMethods()).filter(method -> method.isAnnotationPresent(SubscribeEvent.class)).forEach(method -> {
         try {
            SubscribeEvent annotation = method.getDeclaredAnnotation(SubscribeEvent.class);
            Class<?> eventType = method.getParameterTypes()[0];
            int priority = annotation.value();
            this.listeners.putIfAbsent(eventType, new CopyOnWriteArrayList<>());
            IInvoker invoker = this.createInvoker(subscriberClass, subscriber, method, eventType);
            List<LambdaHandler> handlers = this.listeners.get(eventType);
            handlers.add(new LambdaHandler(invoker, subscriber, priority));
            // Long negation: -Integer.MIN_VALUE overflows back to itself as an
            // int, which sorted MIN_VALUE-priority handlers (RotationHandler)
            // first instead of last and silently dropped their rotations.
            handlers.sort(Comparator.comparingLong(handler -> -(long)handler.getPriority()));
         } catch (Throwable throwable) {
            throw new RuntimeException(throwable);
         }
      });
   }

   private IInvoker createInvoker(Class<?> subscriberClass, Object subscriber, Method method, Class<?> eventType) throws Throwable {
      MethodHandle methodHandle = this.lookup.unreflect(method);
      CallSite callSite = LambdaMetafactory.metafactory(
         this.lookup,
         "invoke",
         MethodType.methodType(IInvoker.class, subscriberClass),
         MethodType.methodType(void.class, AbstractEvent.class),
         methodHandle,
         MethodType.methodType(void.class, eventType)
      );
      MethodHandle target = callSite.getTarget();
      return (IInvoker)target.bindTo(subscriber).invokeExact();
   }

   public void unsubscribe(Object subscriber) {
      for (List<LambdaHandler> value : this.listeners.values()) {
         value.removeIf(handler -> handler.isSubscriber(subscriber));
      }

      this.subscribers.remove(subscriber);
   }
}
