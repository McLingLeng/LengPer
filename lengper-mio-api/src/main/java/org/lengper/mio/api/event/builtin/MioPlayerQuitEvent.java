package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.event.MioEvent;
import org.lengper.mio.api.registry.MioPlayerRef;

/**
 * 玩家退出服务器事件。
 */
public record MioPlayerQuitEvent(MioPlayerRef player) implements MioEvent {
}
