package org.lengper.mio.api;

import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.interop.MioInteropBridge;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.network.MioNetworkManager;
import org.lengper.mio.api.registry.MioRegistryManager;
import org.lengper.mio.api.scheduler.MioScheduler;
import org.lengper.mio.api.service.MioServiceBus;
import org.slf4j.Logger;

import java.nio.file.Path;

/**
 * 澪式插件运行时完整上下文。
 */
public interface MioPluginContext {

    MioEngine engine();

    MioPluginContainer container();

    MioManifest manifest();

    Logger logger();

    Path dataDirectory();

    MioRegistryManager registries();

    MioEventBus eventBus();

    MioServiceBus services();

    MioNetworkManager network();

    MioInteropBridge interop();

    MioScheduler scheduler();

    default MioKey key(final String path) {
        return MioKey.of(manifest().id(), path);
    }
}
