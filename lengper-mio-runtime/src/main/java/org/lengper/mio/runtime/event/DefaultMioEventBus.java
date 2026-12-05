package org.lengper.mio.runtime.event;

import org.lengper.mio.api.event.CancellableMioEvent;
import org.lengper.mio.api.event.MioEvent;
import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.event.MioEventPriority;
import org.lengper.mio.api.event.MioSubscribe;
import org.lengper.mio.api.event.MioSubscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 线程安全、支持继承层级分发、优先级调度与异常隔离的澪式事件总线实现。
 */
public final class DefaultMioEventBus implements MioEventBus {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Mio-EventBus");

    private record RegisteredHandler(
        String ownerPluginId,
        Object listenerInstance,
        Class<? extends MioEvent> eventType,
        MioEventPriority priority,
        boolean ignoreCancelled,
        Consumer<MioEvent> invoker
    ) {
    }

    private final List<RegisteredHandler> handlers = new CopyOnWriteArrayList<>();

    @Override
    @SuppressWarnings("unchecked")
    public void registerListeners(final String ownerPluginId, final Object listener) {
        Objects.requireNonNull(ownerPluginId, "ownerPluginId cannot be null");
        Objects.requireNonNull(listener, "listener cannot be null");

        for (final Method method : listener.getClass().getDeclaredMethods()) {
            final MioSubscribe annotation = method.getAnnotation(MioSubscribe.class);
            if (annotation == null) {
                continue;
            }
            if (method.getParameterCount() != 1) {
                throw new IllegalArgumentException("@MioSubscribe method must accept exactly 1 parameter: " + method);
            }
            final Class<?> paramType = method.getParameterTypes()[0];
            if (!MioEvent.class.isAssignableFrom(paramType)) {
                throw new IllegalArgumentException("@MioSubscribe parameter must implement MioEvent: " + method);
            }
            method.setAccessible(true);
            final Class<? extends MioEvent> eventClass = (Class<? extends MioEvent>) paramType;
            this.handlers.add(new RegisteredHandler(
                ownerPluginId,
                listener,
                eventClass,
                annotation.priority(),
                annotation.ignoreCancelled(),
                event -> {
                    try {
                        method.invoke(listener, event);
                    } catch (Throwable t) {
                        final Throwable cause = t.getCause() != null ? t.getCause() : t;
                        throw new RuntimeException(cause);
                    }
                }
            ));
        }
    }

    @Override
    public void unregisterListener(final Object listener) {
        if (listener == null) return;
        this.handlers.removeIf(h -> h.listenerInstance() == listener);
    }

    @Override
    public void unregisterAll(final String ownerPluginId) {
        if (ownerPluginId == null) return;
        this.handlers.removeIf(h -> ownerPluginId.equals(h.ownerPluginId()));
    }

    @Override
    public <E extends MioEvent> MioSubscription subscribe(
        final String ownerPluginId,
        final Class<E> eventType,
        final MioEventPriority priority,
        final boolean ignoreCancelled,
        final Consumer<E> handler
    ) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(eventType);
        Objects.requireNonNull(priority);
        Objects.requireNonNull(handler);
        final RegisteredHandler entry = new RegisteredHandler(
            ownerPluginId,
            handler,
            eventType,
            priority,
            ignoreCancelled,
            e -> handler.accept(eventType.cast(e))
        );
        this.handlers.add(entry);
        return () -> this.handlers.remove(entry);
    }

    @Override
    public <E extends MioEvent> E post(final E event) {
        Objects.requireNonNull(event, "event cannot be null");
        final List<RegisteredHandler> matching = new ArrayList<>();
        for (final RegisteredHandler h : this.handlers) {
            if (h.eventType().isInstance(event)) {
                matching.add(h);
            }
        }
        if (matching.isEmpty()) {
            return event;
        }
        matching.sort(Comparator.comparingInt(h -> h.priority().ordinal()));
        final boolean cancellable = event instanceof CancellableMioEvent;
        for (final RegisteredHandler h : matching) {
            if (cancellable && h.ignoreCancelled() && ((CancellableMioEvent) event).isCancelled()) {
                continue;
            }
            try {
                h.invoker().accept(event);
            } catch (Throwable t) {
                LOGGER.error("Uncaught exception in Mio event listener (owner={}, event={})",
                    h.ownerPluginId(), event.getClass().getName(), t);
            }
        }
        return event;
    }

    @Override
    public int listenerCount() {
        return this.handlers.size();
    }
}
