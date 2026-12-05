package org.lengper.mio.api.gui;

import org.lengper.mio.api.registry.MioPlayerRef;

/**
 * 容器界面点击事件上下文。
 */
public record MioGuiClickContext(
    MioGuiSession session,
    MioPlayerRef player,
    int slot,
    boolean rightClick,
    boolean shiftClick
) {
}
