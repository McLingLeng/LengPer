package org.lengper.mio.api;

import org.lengper.mio.api.meta.MioManifest;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * 已加载澪式插件的容器描述符，持有元数据、运行状态、类加载器与诊断信息。
 */
public interface MioPluginContainer {

    String id();

    MioManifest manifest();

    MioPluginState state();

    Optional<MioPlugin> instance();

    Path sourcePath();

    Path dataDirectory();

    Logger logger();

    ClassLoader classLoader();

    Set<String> exportedPackages();

    Optional<Throwable> failureCause();

    Instant loadedAt();

    long lastEnableDurationMs();
}
