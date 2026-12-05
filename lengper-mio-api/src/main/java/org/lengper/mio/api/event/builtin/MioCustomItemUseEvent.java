package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.event.CancellableMioEvent;
import org.lengper.mio.api.registry.MioItemContext;
import org.lengper.mio.api.registry.MioItemDefinition;

/**
 * 玩家使用澪式自定义物品时触发的可取消事件（同时对传统 Bukkit 插件可见）。
 */
public final class MioCustomItemUseEvent extends CancellableMioEvent {

    private final MioItemDefinition item;
    private final MioItemContext context;

    public MioCustomItemUseEvent(final MioItemDefinition item, final MioItemContext context) {
        this.item = item;
        this.context = context;
    }

    public MioItemDefinition item() {
        return this.item;
    }

    public MioItemContext context() {
        return this.context;
    }
}
