package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.event.MioEvent;
import org.lengper.mio.api.registry.MioPlayerRef;

/**
 * 玩家进入服务器事件（与 Leaf / Paper Join 流程同步触发）。
 */
public record MioPlayerJoinEvent(MioPlayerRef player) implements MioEvent {
}
