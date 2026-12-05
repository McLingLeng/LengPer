package org.lengper.mio.api.event;

import java.util.function.Consumer;

/**
 * 统一澪式事件总线（支持注解监听与 Lambda 订阅、优先级调度、异常隔离、按插件自动回收）。
 */
public interface MioEventBus {

    void registerListeners(String ownerPluginId, Object listener);

    void unregisterListener(Object listener);

    void unregisterAll(String ownerPluginId);

    <E extends MioEvent> MioSubscription subscribe(
        String ownerPluginId,
        Class<E> eventType,
        MioEventPriority priority,
        boolean ignoreCancelled,
        Consumer<E> handler
    );

    default <E extends MioEvent> MioSubscription subscribe(
        final String ownerPluginId,
        final Class<E> eventType,
        final Consumer<E> handler
    ) {
        return subscribe(ownerPluginId, eventType, MioEventPriority.NORMAL, false, handler);
    }

    <E extends MioEvent> E post(E event);

    int listenerCount();
}
