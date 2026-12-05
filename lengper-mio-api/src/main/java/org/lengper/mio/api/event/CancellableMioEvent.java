package org.lengper.mio.api.event;

/**
 * 可取消的澪式事件基类。
 */
public abstract class CancellableMioEvent implements MioEvent {

    private boolean cancelled;

    public boolean isCancelled() {
        return this.cancelled;
    }

    public void setCancelled(final boolean cancelled) {
        this.cancelled = cancelled;
    }
}
