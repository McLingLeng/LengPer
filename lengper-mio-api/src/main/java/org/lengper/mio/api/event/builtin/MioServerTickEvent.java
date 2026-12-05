package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.event.MioEvent;

/**
 * 服务端主线程每 Tick 事件。
 */
public record MioServerTickEvent(long tickCount) implements MioEvent {
}
