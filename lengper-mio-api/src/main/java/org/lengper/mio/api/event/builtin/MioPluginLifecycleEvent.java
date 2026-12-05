package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.MioLifecycleStage;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.event.MioEvent;

/**
 * 澪式插件生命周期变迁事件。
 */
public record MioPluginLifecycleEvent(
    MioPluginContainer plugin,
    MioLifecycleStage stage
) implements MioEvent {
}
