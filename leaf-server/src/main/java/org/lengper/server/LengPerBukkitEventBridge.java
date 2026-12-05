package org.lengper.server;

import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.lengper.mio.api.event.CancellableMioEvent;
import org.lengper.mio.api.event.MioEvent;
import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.event.MioEventPriority;
import org.lengper.mio.api.event.builtin.MioBukkitBridgeEvent;

/**
 * 双向事件桥接器：
 * <ul>
 *   <li>Mio -> Bukkit：将任意 {@link MioEvent} 镜像发布为 {@link MioBridgeBukkitEvent}，供传统 Bukkit/Paper 插件用 {@code @EventHandler} 监听甚至取消；</li>
 *   <li>Bukkit -> Mio：将 Bukkit 事件包装为 {@link MioBukkitBridgeEvent} 推入 {@link MioEventBus}，支持反向取消传播。</li>
 * </ul>
 */
public final class LengPerBukkitEventBridge {

    private final MioEventBus eventBus;

    public LengPerBukkitEventBridge(final MioEventBus eventBus) {
        this.eventBus = eventBus;
    }

    public void install() {
        this.eventBus.subscribe(
            "lengper-core",
            MioEvent.class,
            MioEventPriority.HIGHEST,
            false,
            event -> {
                if (event instanceof MioBukkitBridgeEvent) {
                    return; // prevent bridge echo loop
                }
                if (Bukkit.getServer() == null) {
                    return;
                }
                final MioBridgeBukkitEvent bukkitEvent = new MioBridgeBukkitEvent(event);
                Bukkit.getPluginManager().callEvent(bukkitEvent);
                if (bukkitEvent.isCancelled() && event instanceof CancellableMioEvent cancellable) {
                    cancellable.setCancelled(true);
                }
            }
        );
    }

    public void forwardBukkitEvent(final Event nativeEvent) {
        final MioBukkitBridgeEvent bridged = new MioBukkitBridgeEvent(nativeEvent.getClass().getName(), nativeEvent);
        if (nativeEvent instanceof Cancellable c) {
            bridged.setCancelled(c.isCancelled());
        }
        this.eventBus.post(bridged);
        if (nativeEvent instanceof Cancellable c && bridged.isCancelled()) {
            c.setCancelled(true);
        }
    }

    /**
     * 暴露给传统 Bukkit/Paper 插件的原生 Bukkit 事件包装类。
     */
    public static final class MioBridgeBukkitEvent extends Event implements Cancellable {

        private static final HandlerList HANDLERS = new HandlerList();

        private final MioEvent mioEvent;
        private boolean cancelled;

        public MioBridgeBukkitEvent(final MioEvent mioEvent) {
            super(!Bukkit.isPrimaryThread());
            this.mioEvent = mioEvent;
            if (mioEvent instanceof CancellableMioEvent c) {
                this.cancelled = c.isCancelled();
            }
        }

        public MioEvent getMioEvent() {
            return this.mioEvent;
        }

        @Override
        public boolean isCancelled() {
            return this.cancelled;
        }

        @Override
        public void setCancelled(final boolean cancel) {
            this.cancelled = cancel;
            if (this.mioEvent instanceof CancellableMioEvent c) {
                c.setCancelled(cancel);
            }
        }

        @Override
        public @NotNull HandlerList getHandlers() {
            return HANDLERS;
        }

        public static @NotNull HandlerList getHandlerList() {
            return HANDLERS;
        }
    }
}
