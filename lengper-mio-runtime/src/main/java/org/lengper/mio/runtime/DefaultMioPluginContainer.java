package org.lengper.mio.runtime;

import org.lengper.mio.api.MioPlugin;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.MioPluginState;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.runtime.loader.MioClassLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * 可变内部插件容器，实现对外只读的 {@link MioPluginContainer} 视图。
 */
public final class DefaultMioPluginContainer implements MioPluginContainer {

    private final String id;
    private volatile MioManifest manifest;
    private final Path sourcePath;
    private final Path dataDirectory;
    private final Logger logger;
    private volatile MioPluginState state;
    private volatile MioPlugin instance;
    private volatile ClassLoader classLoader;
    private volatile Throwable failureCause;
    private volatile Instant loadedAt;
    private volatile long lastEnableDurationMs;

    public DefaultMioPluginContainer(
        final MioManifest manifest,
        final Path sourcePath,
        final Path dataDirectory
    ) {
        this.id = manifest.id();
        this.manifest = manifest;
        this.sourcePath = sourcePath;
        this.dataDirectory = dataDirectory;
        this.logger = LoggerFactory.getLogger("MioPlugin/" + manifest.name());
        this.state = MioPluginState.DISCOVERED;
        this.loadedAt = Instant.now();
    }

    @Override public String id() { return this.id; }
    @Override public MioManifest manifest() { return this.manifest; }
    @Override public MioPluginState state() { return this.state; }
    @Override public Optional<MioPlugin> instance() { return Optional.ofNullable(this.instance); }
    @Override public Path sourcePath() { return this.sourcePath; }
    @Override public Path dataDirectory() { return this.dataDirectory; }
    @Override public Logger logger() { return this.logger; }
    @Override public ClassLoader classLoader() { return this.classLoader; }
    @Override public Set<String> exportedPackages() { return this.manifest.exports(); }
    @Override public Optional<Throwable> failureCause() { return Optional.ofNullable(this.failureCause); }
    @Override public Instant loadedAt() { return this.loadedAt; }
    @Override public long lastEnableDurationMs() { return this.lastEnableDurationMs; }

    public void setManifest(final MioManifest manifest) { this.manifest = manifest; }
    public void setState(final MioPluginState state) { this.state = state; }
    public void setInstance(final MioPlugin instance) { this.instance = instance; }
    public void setClassLoader(final ClassLoader classLoader) { this.classLoader = classLoader; }
    public void setFailureCause(final Throwable failureCause) { this.failureCause = failureCause; }
    public void setLoadedAt(final Instant loadedAt) { this.loadedAt = loadedAt; }
    public void setLastEnableDurationMs(final long durationMs) { this.lastEnableDurationMs = durationMs; }

    public void closeClassLoaderQuietly() {
        final ClassLoader cl = this.classLoader;
        this.classLoader = null;
        if (cl instanceof MioClassLoader mioCl) {
            try {
                mioCl.close();
            } catch (Exception e) {
                this.logger.warn("Failed to close MioClassLoader for '{}'", this.id, e);
            }
        }
    }
}
