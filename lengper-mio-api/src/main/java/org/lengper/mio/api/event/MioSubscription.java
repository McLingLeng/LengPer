package org.lengper.mio.api.event;

/**
 * 已注册事件监听的订阅句柄，可主动取消订阅。
 */
@FunctionalInterface
public interface MioSubscription {

    void unsubscribe();
}
