package gg.llwvm.core.event;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Priority-ordered event bus. Higher priority runs first.
 * Modules subscribe only while enabled, so disabled modules cost nothing.
 */
public final class EventBus {
    public interface Listener<T extends Event> {
        void on(T event);
    }

    private record Subscription(Class<? extends Event> type, int priority, Object owner,
                                Listener<? extends Event> listener) {}

    private final Map<Class<? extends Event>, List<Subscription>> listeners = new HashMap<>();

    public <T extends Event> void subscribe(Class<T> type, Object owner, int priority, Listener<T> listener) {
        listeners.computeIfAbsent(type, k -> new ArrayList<>())
                .add(new Subscription(type, priority, owner, listener));
    }

    /** Registers all @Subscribe-annotated single-argument methods of a class (static handlers). */
    public void subscribeClass(Class<?> owner) {
        subscribeDeclared(owner, owner);
    }

    /** Registers all @Subscribe-annotated single-argument methods of an object's class. */
    public void subscribeAll(Object owner) {
        subscribeDeclared(owner.getClass(), owner);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void subscribeDeclared(Class<?> declaredIn, Object owner) {
        for (Method method : declaredIn.getDeclaredMethods()) {
            Subscribe annotation = method.getAnnotation(Subscribe.class);
            if (annotation == null) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length != 1 || !Event.class.isAssignableFrom(params[0])) continue;
            method.setAccessible(true);
            Class<? extends Event> type = (Class<? extends Event>) params[0];
            subscribe(type, owner, annotation.priority(), event -> {
                try {
                    method.invoke(owner, event);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new RuntimeException("Event handler failed: " + method.getName(), e);
                }
            });
        }
    }

    public void unsubscribe(Object owner) {
        for (List<Subscription> list : listeners.values()) {
            list.removeIf(sub -> sub.owner() == owner);
        }
    }

    @SuppressWarnings("unchecked")
    public void post(Event event) {
        List<Subscription> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty()) return;
        // Stable sort by descending priority (insertion order preserved for ties).
        List<Subscription> ordered = new ArrayList<>(list);
        ordered.sort(Comparator.comparingInt(Subscription::priority).reversed());
        for (Subscription sub : ordered) {
            ((Listener<Event>) sub.listener()).on(event);
            if (event.isCancelled() && event instanceof Events.CancellableEvent) break;
        }
    }
}
