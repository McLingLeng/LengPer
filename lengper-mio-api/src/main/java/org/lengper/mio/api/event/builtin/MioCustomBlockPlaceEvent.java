package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.event.CancellableMioEvent;
import org.lengper.mio.api.registry.MioBlockContext;
import org.lengper.mio.api.registry.MioBlockDefinition;

/**
 * 放置澪式自定义方块事件。
 */
public final class MioCustomBlockPlaceEvent extends CancellableMioEvent {

    private final MioBlockDefinition block;
    private final MioBlockContext context;

    public MioCustomBlockPlaceEvent(final MioBlockDefinition block, final MioBlockContext context) {
        this.block = block;
        this.context = context;
    }

    public MioBlockDefinition block() {
        return this.block;
    }

    public MioBlockContext context() {
        return this.context;
    }
}
