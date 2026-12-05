package org.lengper.mio.runtime.interop;

import org.lengper.mio.api.MioEngine;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.MioPluginState;
import org.lengper.mio.api.interop.MioCompatibilityReport;
import org.lengper.mio.api.interop.MioInteropBridge;
import org.lengper.mio.runtime.MioServerHost;
import org.lengper.mio.runtime.loader.MioClassLoaderGraph;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 澪式插件与 Bukkit/Paper 插件、Leaf 模组协议层全兼容互通桥实现。
 */
public final class DefaultMioInteropBridge implements MioInteropBridge {

    private final MioEngine engine;
    private final MioServerHost host;
    private final MioClassLoaderGraph classLoaderGraph;

    public DefaultMioInteropBridge(
        final MioEngine engine,
        final MioServerHost host,
        final MioClassLoaderGraph classLoaderGraph
    ) {
        this.engine = Objects.requireNonNull(engine);
        this.host = Objects.requireNonNull(host);
        this.classLoaderGraph = Objects.requireNonNull(classLoaderGraph);
    }

    @Override
    public boolean isBukkitPluginPresent(final String pluginName) {
        return this.host.isBukkitPluginPresent(pluginName);
    }

    @Override
    public Set<String> getBukkitPluginNames() {
        return this.host.getBukkitPluginNames();
    }

    @Override
    public Optional<Object> getBukkitPlugin(final String pluginName) {
        return this.host.getBukkitPlugin(pluginName);
    }

    @Override
    public Set<String> getActiveModProtocolNamespaces() {
        return this.host.getActiveModProtocolNamespaces();
    }

    @Override
    public Optional<Class<?>> resolveSharedClass(final String className) {
        return this.classLoaderGraph.resolveSharedClass(className);
    }

    @Override
    public Optional<Object> createNativeItemStack(final MioKey itemId, final int amount) {
        return this.host.createNativeItemStack(itemId, amount);
    }

    @Override
    public Optional<MioKey> identifyNativeItemStack(final Object nativeItemStack) {
        return this.host.identifyNativeItemStack(nativeItemStack);
    }

    @Override
    public MioCompatibilityReport generateCompatibilityReport() {
        final List<String> enabled = new ArrayList<>();
        final List<String> failed = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();

        for (final MioPluginContainer container : this.engine.getPlugins()) {
            if (container.state() == MioPluginState.ENABLED) {
                enabled.add(container.id() + "@" + container.manifest().version());
            } else if (container.state() == MioPluginState.FAILED) {
                final String reason = container.failureCause().map(Throwable::getMessage).orElse("unknown");
                failed.add(container.id() + " (" + reason + ")");
                warnings.add("Mio plugin '" + container.id() + "' failed: " + reason);
            }
        }

        final Map<String, Set<String>> conflicts = this.engine.getTransformers().detectPotentialConflicts();
        for (final Map.Entry<String, Set<String>> conflict : conflicts.entrySet()) {
            warnings.add("Multiple Mio plugins transform target '" + conflict.getKey() + "': " + conflict.getValue());
        }

        return new MioCompatibilityReport(
            this.engine.getCoreName(),
            this.engine.getMinecraftVersion(),
            Instant.now(),
            enabled,
            failed,
            this.host.getBukkitPluginNames(),
            this.host.getActiveModProtocolNamespaces(),
            this.engine.getRegistries().items().size(),
            this.engine.getRegistries().blocks().size(),
            this.engine.getRegistries().entities().size(),
            this.engine.getRegistries().recipes().size(),
            this.engine.getNetwork().getChannels().size(),
            this.engine.getTransformers().getTransformers().size(),
            conflicts,
            warnings
        );
    }
}
