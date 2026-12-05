package org.lengper.mio.runtime;

import java.nio.file.Path;
import java.util.Objects;

/**
 * 澪式插件引擎运行时配置。
 */
public record MioRuntimeConfig(
    Path pluginsDirectory,
    boolean bytecodeTransformEnabled,
    boolean allowCorePackageTransform,
    boolean strictMinecraftVersionCheck,
    boolean bukkitInteropEnabled,
    boolean modProtocolBridgeEnabled,
    boolean hotReloadEnabled,
    boolean debugLogging
) {
    public MioRuntimeConfig {
        Objects.requireNonNull(pluginsDirectory, "pluginsDirectory cannot be null");
    }

    public static MioRuntimeConfig defaults(final Path pluginsDirectory) {
        return new MioRuntimeConfig(
            pluginsDirectory,
            true,
            false,
            true,
            true,
            true,
            true,
            false
        );
    }
}
