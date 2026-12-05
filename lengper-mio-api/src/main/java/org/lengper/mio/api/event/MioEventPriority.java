package org.lengper.mio.api.event;

/**
 * 事件监听执行优先级（与 Bukkit EventPriority 保持语义一致，便于双向桥接）。
 */
public enum MioEventPriority {
    LOWEST,
    LOW,
    NORMAL,
    HIGH,
    HIGHEST,
    MONITOR
}
