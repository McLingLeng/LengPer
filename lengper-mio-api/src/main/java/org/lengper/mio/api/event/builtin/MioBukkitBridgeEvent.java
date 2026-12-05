package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.event.CancellableMioEvent;

import java.util.Optional;

/**
 * Bukkit / Paper 原生事件桥接包装事件：允许澪式插件统一监听或拦截被转发的 Bukkit 事件。
 */
public final class MioBukkitBridgeEvent extends CancellableMioEvent {

    private final String bukkitEventClassName;
    private final Object nativeBukkitEvent;

    public MioBukkitBridgeEvent(final String bukkitEventClassName, final Object nativeBukkitEvent) {
        this.bukkitEventClassName = bukkitEventClassName;
        this.nativeBukkitEvent = nativeBukkitEvent;
    }

    public String bukkitEventClassName() {
        return this.bukkitEventClassName;
    }

    public Object nativeBukkitEvent() {
        return this.nativeBukkitEvent;
    }

    public <T> Optional<T> unwrap(final Class<T> eventClass) {
        if (eventClass.isInstance(this.nativeBukkitEvent)) {
            return Optional.of(eventClass.cast(this.nativeBukkitEvent));
        }
        return Optional.empty();
    }
}
