package org.lengper.mio.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.lengper.mio.api.MioEngine;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioLifecycleStage;
import org.lengper.mio.api.MioPlugin;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.MioPluginState;
import org.lengper.mio.api.MioReloadResult;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.bytecode.MioBytecodeTransformer;
import org.lengper.mio.api.bytecode.MioTransformerRegistry;
import org.lengper.mio.api.client.MioAssetManifest;
import org.lengper.mio.api.client.MioClientGameplayRegistry;
import org.lengper.mio.api.client.MioClientProtocol;
import org.lengper.mio.api.client.MioClientSyncBundle;
import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.event.builtin.MioPluginLifecycleEvent;
import org.lengper.mio.api.event.builtin.MioServerTickEvent;
import org.lengper.mio.api.gui.MioGuiManager;
import org.lengper.mio.api.interop.MioInteropBridge;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.network.MioNetworkManager;
import org.lengper.mio.api.registry.MioRegistryManager;
import org.lengper.mio.api.scheduler.MioScheduler;
import org.lengper.mio.api.service.MioServiceBus;
import org.lengper.mio.api.sync.MioAgentStatus;
import org.lengper.mio.api.sync.MioRegistrySnapshot;
import org.lengper.mio.runtime.bytecode.DefaultMioTransformerRegistry;
import org.lengper.mio.runtime.client.DefaultMioClientGameplayRegistry;
import org.lengper.mio.runtime.client.MioAssetStreamPacker;
import org.lengper.mio.runtime.client.MioServerClientSyncCoordinator;
import org.lengper.mio.runtime.event.DefaultMioEventBus;
import org.lengper.mio.runtime.interop.DefaultMioInteropBridge;
import org.lengper.mio.runtime.loader.MioClassLoader;
import org.lengper.mio.runtime.loader.MioClassLoaderGraph;
import org.lengper.mio.runtime.meta.MioDependencyResolver;
import org.lengper.mio.runtime.meta.MioManifestParser;
import org.lengper.mio.runtime.network.DefaultMioNetworkManager;
import org.lengper.mio.runtime.registry.DefaultMioRegistryManager;
import org.lengper.mio.runtime.scheduler.DefaultMioScheduler;
import org.lengper.mio.runtime.service.DefaultMioServiceBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * LengPer 自研「澪式插件引擎」（Mio Plugin Engine）核心运行时实现。
 * <p>
 * 负责驱动自研类模组插件的完整多阶段生命周期，并与 Minecraft 26.2 / Leaf / Paper / Bukkit 插件无缝协同运行。
 */
public final class LengPerMioEngine implements MioEngine {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Mio");

    private final MioRuntimeConfig config;
    private final MioServerHost host;
    private final ClassLoader parentClassLoader;

    private final DefaultMioTransformerRegistry transformers;
    private final MioClassLoaderGraph classLoaderGraph;
    private final DefaultMioRegistryManager registries;
    private final DefaultMioEventBus eventBus;
    private final DefaultMioServiceBus serviceBus;
    private final DefaultMioNetworkManager networkManager;
    private final DefaultMioScheduler scheduler;
    private final DefaultMioInteropBridge interopBridge;
    private final DefaultMioClientGameplayRegistry clientGameplay;
    private final MioAssetStreamPacker assetPacker;
    private final MioServerClientSyncCoordinator clientSyncCoordinator;

    private final Map<String, DefaultMioPluginContainer> containers = new LinkedHashMap<>();
    private final List<String> loadOrder = new ArrayList<>();
    private volatile MioLifecycleStage currentStage = MioLifecycleStage.UNINITIALIZED;

    public LengPerMioEngine(final MioRuntimeConfig config, final MioServerHost host) {
        this(config, host, LengPerMioEngine.class.getClassLoader());
    }

    public LengPerMioEngine(
        final MioRuntimeConfig config,
        final MioServerHost host,
        final ClassLoader parentClassLoader
    ) {
        this.config = Objects.requireNonNull(config, "config cannot be null");
        this.host = Objects.requireNonNull(host, "host cannot be null");
        this.parentClassLoader = Objects.requireNonNull(parentClassLoader, "parentClassLoader cannot be null");

        this.transformers = new DefaultMioTransformerRegistry(
            config.bytecodeTransformEnabled(),
            config.allowCorePackageTransform()
        );
        this.classLoaderGraph = new MioClassLoaderGraph(this.transformers, this.host);
        this.registries = new DefaultMioRegistryManager(this.host);
        this.eventBus = new DefaultMioEventBus();
        this.serviceBus = new DefaultMioServiceBus(this.host);
        this.networkManager = new DefaultMioNetworkManager(this.eventBus, this.host);
        this.scheduler = new DefaultMioScheduler(this.host);
        this.interopBridge = new DefaultMioInteropBridge(this, this.host, this.classLoaderGraph);
        this.clientGameplay = new DefaultMioClientGameplayRegistry(this.host);
        this.assetPacker = new MioAssetStreamPacker();
        this.clientSyncCoordinator = new MioServerClientSyncCoordinator(this, this.assetPacker, this.clientGameplay);

        MioEngine.Holder.bind(this);
    }

    /**
     * 阶段 1（PRE_BOOTSTRAP）：扫描 {@code mio-plugins/} 目录，解析 {@code mio.json}，
     * 校验 26.2 固定版本与依赖拓扑，创建混合类加载器并装载声明的字节码转换器。
     */
    public synchronized void preBootstrap() {
        if (this.currentStage != MioLifecycleStage.UNINITIALIZED) {
            return;
        }
        this.currentStage = MioLifecycleStage.PRE_BOOTSTRAP;
        LOGGER.info("Initializing {} Mio Plugin Engine v{} (pinned Minecraft {})...",
            MioVersionGuard.CORE_NAME, MioVersionGuard.MIO_API_VERSION, MioVersionGuard.PINNED_MC_VERSION);

        ensureDirectoryExists(this.config.pluginsDirectory());

        final Map<String, MioManifest> discoveredManifests = new LinkedHashMap<>();
        final Map<String, Path> discoveredPaths = new LinkedHashMap<>();

        discoverPluginJars(discoveredManifests, discoveredPaths);

        final MioDependencyResolver.ResolutionResult resolution = MioDependencyResolver.resolve(
            discoveredManifests,
            this.host::isBukkitPluginPresent,
            this.config.strictMinecraftVersionCheck()
        );

        // Record rejected plugins cleanly so admins can see exact failure reason in /mio list
        for (final Map.Entry<String, String> rej : resolution.rejectedPlugins().entrySet()) {
            final MioManifest manifest = discoveredManifests.get(rej.getKey());
            final Path jarPath = discoveredPaths.get(rej.getKey());
            if (manifest != null) {
                final DefaultMioPluginContainer container = new DefaultMioPluginContainer(
                    manifest,
                    jarPath,
                    this.config.pluginsDirectory().resolve(manifest.id())
                );
                container.setState(MioPluginState.FAILED);
                container.setFailureCause(new IllegalStateException(rej.getValue()));
                this.containers.put(manifest.id(), container);
                LOGGER.error("Rejected Mio plugin '{}' ({}): {}", manifest.id(), jarPath.getFileName(), rej.getValue());
            }
        }

        // Phase 1a: Create classloaders & register exported packages in topological order
        for (final String id : resolution.loadOrder()) {
            final MioManifest manifest = discoveredManifests.get(id);
            final Path jarPath = discoveredPaths.get(id);
            final Path dataDir = this.config.pluginsDirectory().resolve(id);
            ensureDirectoryExists(dataDir);

            final DefaultMioPluginContainer container = new DefaultMioPluginContainer(manifest, jarPath, dataDir);
            this.containers.put(id, container);
            this.loadOrder.add(id);

            try {
                final MioClassLoader loader = new MioClassLoader(id, jarPath, this.parentClassLoader, this.classLoaderGraph);
                container.setClassLoader(loader);
                this.classLoaderGraph.register(id, loader, manifest.exports());
                bindAgentClassLoaderIfAttached(id, loader);
                container.setState(MioPluginState.LOADED);
            } catch (Throwable t) {
                markFailed(container, "Failed to create MioClassLoader", t);
            }
        }

        // Phase 1b: Load manifest-declared bytecode transformers BEFORE instantiating entrypoints
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container.state() != MioPluginState.LOADED) {
                continue;
            }
            for (final String transformerClassName : container.manifest().transformers()) {
                try {
                    final Class<?> raw = container.classLoader().loadClass(transformerClassName);
                    if (!MioBytecodeTransformer.class.isAssignableFrom(raw)) {
                        throw new IllegalArgumentException(transformerClassName + " does not implement MioBytecodeTransformer");
                    }
                    final MioBytecodeTransformer transformer = (MioBytecodeTransformer) raw.getDeclaredConstructor().newInstance();
                    this.transformers.registerTransformer(id, transformer);
                } catch (Throwable t) {
                    markFailed(container, "Failed to load MioBytecodeTransformer '" + transformerClassName + "'", t);
                    break;
                }
            }
        }

        // Phase 1c: Instantiate MioPlugin entrypoints & invoke onPreBootstrap
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container.state() != MioPluginState.LOADED) {
                continue;
            }
            try {
                final MioPlugin plugin = instantiateEntrypoint(container);
                container.setInstance(plugin);
                plugin.onPreBootstrap(DefaultMioContexts.bootstrapContext(this, container));
                this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.PRE_BOOTSTRAP));
            } catch (Throwable t) {
                markFailed(container, "Failed during PRE_BOOTSTRAP", t);
            }
        }

        LOGGER.info("LengPer Mio PRE_BOOTSTRAP complete: {} loaded, {} rejected/failed.",
            countByState(MioPluginState.LOADED), countByState(MioPluginState.FAILED));
    }

    /**
     * 阶段 2（BOOTSTRAP）：在 Minecraft 核心 Bootstrap 之后触发。
     */
    public synchronized void bootstrap() {
        if (this.currentStage == MioLifecycleStage.UNINITIALIZED) {
            preBootstrap();
        }
        this.currentStage = MioLifecycleStage.BOOTSTRAP;
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container.state() != MioPluginState.LOADED || container.instance().isEmpty()) {
                continue;
            }
            try {
                container.instance().get().onBootstrap(DefaultMioContexts.bootstrapContext(this, container));
                container.setState(MioPluginState.BOOTSTRAPPED);
                this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.BOOTSTRAP));
            } catch (Throwable t) {
                markFailed(container, "Failed during BOOTSTRAP", t);
            }
        }
    }

    /**
     * 阶段 3（REGISTRY_REGISTER）：打开类模组内容注册表，依次执行每个澪式插件的 {@link MioPlugin#onRegisterContent}，完成后冻结注册表。
     */
    public synchronized void registerContent() {
        if (this.currentStage.ordinal() < MioLifecycleStage.BOOTSTRAP.ordinal()) {
            bootstrap();
        }
        this.currentStage = MioLifecycleStage.REGISTRY_REGISTER;
        this.registries.unfreezeAll();
        try {
            for (final String id : this.loadOrder) {
                final DefaultMioPluginContainer container = this.containers.get(id);
                if (container.state() != MioPluginState.BOOTSTRAPPED || container.instance().isEmpty()) {
                    continue;
                }
                try {
                    container.instance().get().onRegisterContent(DefaultMioContexts.contentContext(this, container));
                    container.setState(MioPluginState.REGISTERED);
                    this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.REGISTRY_REGISTER));
                } catch (Throwable t) {
                    markFailed(container, "Failed during REGISTRY_REGISTER", t);
                }
            }
        } finally {
            this.registries.freezeAll();
        }
        // Pack all plugin client assets/ concurrently for CAS streaming to joining LengPer Clients
        this.assetPacker.rebuildFromContainers(List.copyOf(this.containers.values()));

        LOGGER.info("LengPer Mio Registry frozen: {} items, {} blocks, {} entities, {} recipes, {} channels, {} client asset bundles.",
            this.registries.items().size(),
            this.registries.blocks().size(),
            this.registries.entities().size(),
            this.registries.recipes().size(),
            this.networkManager.getChannels().size(),
            this.assetPacker.getManifest().bundles().size());
    }

    /**
     * 阶段 4（COMMON_SETUP）：与传统 Bukkit STARTUP 插件同步执行通用初始化。
     */
    public synchronized void commonSetup() {
        if (this.currentStage.ordinal() < MioLifecycleStage.REGISTRY_REGISTER.ordinal()) {
            registerContent();
        }
        this.currentStage = MioLifecycleStage.COMMON_SETUP;
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container.state() != MioPluginState.REGISTERED || container.instance().isEmpty()) {
                continue;
            }
            try {
                container.instance().get().onCommonSetup(DefaultMioContexts.pluginContext(this, container));
                this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.COMMON_SETUP));
            } catch (Throwable t) {
                markFailed(container, "Failed during COMMON_SETUP", t);
            }
        }
    }

    /**
     * 阶段 5（SERVER_STARTING）：启用全部澪式插件，使其与传统 Bukkit/Paper 插件并和运行。
     */
    public synchronized void enableAll() {
        if (this.currentStage.ordinal() < MioLifecycleStage.COMMON_SETUP.ordinal()) {
            commonSetup();
        }
        this.currentStage = MioLifecycleStage.SERVER_STARTING;
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container.state() != MioPluginState.REGISTERED || container.instance().isEmpty()) {
                continue;
            }
            enableContainer(container);
        }
    }

    /**
     * 阶段 6（SERVER_STARTED）：通知全部已启用澪式插件服务器启动完毕。
     */
    public synchronized void serverStarted() {
        if (this.currentStage.ordinal() < MioLifecycleStage.SERVER_STARTING.ordinal()) {
            enableAll();
        }
        this.currentStage = MioLifecycleStage.SERVER_STARTED;
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container.state() == MioPluginState.ENABLED && container.instance().isPresent()) {
                try {
                    container.instance().get().onServerStarted(DefaultMioContexts.pluginContext(this, container));
                    this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.SERVER_STARTED));
                } catch (Throwable t) {
                    LOGGER.error("Error in onServerStarted for Mio plugin '{}'", id, t);
                }
            }
        }
        LOGGER.info("LengPer Mio Engine READY: {}/{} Mio plugins enabled alongside {} Bukkit/Paper plugins.",
            countByState(MioPluginState.ENABLED), this.containers.size(), this.host.getBukkitPluginNames().size());
    }

    /**
     * 主线程每 Tick 驱动入口。
     */
    public void tick(final long tickCount) {
        if (this.currentStage != MioLifecycleStage.SERVER_STARTED && this.currentStage != MioLifecycleStage.SERVER_STARTING) {
            return;
        }
        this.scheduler.tick(tickCount);
        for (final String id : this.loadOrder) {
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container != null && container.state() == MioPluginState.ENABLED && container.instance().isPresent()) {
                try {
                    container.instance().get().onTick(tickCount);
                } catch (Throwable t) {
                    LOGGER.error("Uncaught exception in MioPlugin#onTick for '{}'", id, t);
                }
            }
        }
        this.eventBus.post(new MioServerTickEvent(tickCount));
    }

    /**
     * 优雅关闭所有澪式插件并清理资源。
     */
    public synchronized void shutdown() {
        if (this.currentStage == MioLifecycleStage.STOPPED) {
            return;
        }
        this.currentStage = MioLifecycleStage.STOPPING;
        LOGGER.info("Shutting down LengPer Mio Plugin Engine...");

        // Reverse topological order for safe dependency teardown
        final List<String> reverseOrder = new ArrayList<>(this.loadOrder);
        Collections.reverse(reverseOrder);
        for (final String id : reverseOrder) {
            disablePlugin(id);
            final DefaultMioPluginContainer container = this.containers.get(id);
            if (container != null) {
                this.classLoaderGraph.unregister(id);
                container.closeClassLoaderQuietly();
            }
        }
        this.clientSyncCoordinator.shutdown();
        this.scheduler.shutdown();
        this.currentStage = MioLifecycleStage.STOPPED;
        MioEngine.Holder.unbind(this);
        LOGGER.info("LengPer Mio Plugin Engine stopped cleanly.");
    }

    /**
     * 允许核心内建模块或测试直接注册内存态 Mio 插件实例（无需打包 JAR）。
     */
    public synchronized MioPluginContainer registerEmbeddedPlugin(final MioManifest manifest, final MioPlugin instance) {
        Objects.requireNonNull(manifest);
        Objects.requireNonNull(instance);
        final Path dataDir = this.config.pluginsDirectory().resolve(manifest.id());
        ensureDirectoryExists(dataDir);
        final DefaultMioPluginContainer container = new DefaultMioPluginContainer(manifest, dataDir, dataDir);
        container.setClassLoader(instance.getClass().getClassLoader());
        container.setInstance(instance);
        container.setState(MioPluginState.LOADED);
        this.containers.put(manifest.id(), container);
        if (!this.loadOrder.contains(manifest.id())) {
            this.loadOrder.add(manifest.id());
        }
        if (this.currentStage.ordinal() >= MioLifecycleStage.PRE_BOOTSTRAP.ordinal()) {
            instance.onPreBootstrap(DefaultMioContexts.bootstrapContext(this, container));
        }
        if (this.currentStage.ordinal() >= MioLifecycleStage.BOOTSTRAP.ordinal()) {
            instance.onBootstrap(DefaultMioContexts.bootstrapContext(this, container));
            container.setState(MioPluginState.BOOTSTRAPPED);
        }
        if (this.currentStage.ordinal() >= MioLifecycleStage.REGISTRY_REGISTER.ordinal()) {
            final boolean wasFrozen = this.registries.items().isFrozen();
            if (wasFrozen) this.registries.unfreezeAll();
            try {
                instance.onRegisterContent(DefaultMioContexts.contentContext(this, container));
                container.setState(MioPluginState.REGISTERED);
            } finally {
                if (wasFrozen) this.registries.freezeAll();
            }
        }
        if (this.currentStage.ordinal() >= MioLifecycleStage.COMMON_SETUP.ordinal()) {
            instance.onCommonSetup(DefaultMioContexts.pluginContext(this, container));
        }
        if (this.currentStage.ordinal() >= MioLifecycleStage.SERVER_STARTING.ordinal()) {
            enableContainer(container);
        }
        return container;
    }

    @Override public MioLifecycleStage getCurrentStage() { return this.currentStage; }
    @Override public Path getPluginsDirectory() { return this.config.pluginsDirectory(); }
    @Override public Collection<MioPluginContainer> getPlugins() { return List.copyOf(this.containers.values()); }
    @Override public List<String> getLoadOrder() { return List.copyOf(this.loadOrder); }
    @Override public Optional<MioPluginContainer> getPlugin(final String pluginId) { return Optional.ofNullable(this.containers.get(pluginId)); }
    @Override public boolean isPluginEnabled(final String pluginId) {
        final DefaultMioPluginContainer c = this.containers.get(pluginId);
        return c != null && c.state() == MioPluginState.ENABLED;
    }

    @Override public MioRegistryManager getRegistries() { return this.registries; }
    @Override public MioEventBus getEventBus() { return this.eventBus; }
    @Override public MioServiceBus getServices() { return this.serviceBus; }
    @Override public MioNetworkManager getNetwork() { return this.networkManager; }
    @Override public MioTransformerRegistry getTransformers() { return this.transformers; }
    @Override public MioInteropBridge getInterop() { return this.interopBridge; }
    @Override public MioScheduler getScheduler() { return this.scheduler; }
    @Override public MioGuiManager getGuiManager() { return this.host.getGuiManager(); }

    @Override
    public MioAgentStatus getAgentStatus() {
        try {
            final Class<?> bridge = Class.forName("org.lengper.agent.LengPerAgentBridge", false, this.parentClassLoader);
            final Object status = bridge.getMethod("getStatus").invoke(null);
            if (status instanceof MioAgentStatus s) {
                return s;
            }
        } catch (Throwable ignored) {
            // Running without -javaagent:lengper-agent.jar
        }
        return MioAgentStatus.DETACHED;
    }

    @Override
    public MioRegistrySnapshot createRegistrySnapshot() {
        final List<MioRegistrySnapshot.ItemEntry> items = this.registries.items().values().stream()
            .map(i -> new MioRegistrySnapshot.ItemEntry(
                i.id().asString(), i.displayName(), i.baseMaterial(), i.customModelData(), i.maxStackSize()
            )).toList();
        final List<MioRegistrySnapshot.BlockEntry> blocks = this.registries.blocks().values().stream()
            .map(b -> new MioRegistrySnapshot.BlockEntry(
                b.id().asString(), b.displayName(), b.baseBlockMaterial(), b.hardness(), b.lightLevel(), b.immovable()
            )).toList();
        final List<MioRegistrySnapshot.EntityEntry> entities = this.registries.entities().values().stream()
            .map(e -> new MioRegistrySnapshot.EntityEntry(
                e.id().asString(), e.displayName(), e.baseEntityType(), e.maxHealth()
            )).toList();
        final List<MioRegistrySnapshot.EnchantmentEntry> enchants = this.registries.enchantments().values().stream()
            .map(e -> new MioRegistrySnapshot.EnchantmentEntry(
                e.id().asString(), e.displayName(), e.maxLevel(), e.weight()
            )).toList();
        final List<String> components = this.registries.dataComponents().keys().stream().map(MioKey::asString).toList();
        final List<String> channels = this.networkManager.getRegisteredChannelIds().stream().map(MioKey::asString).toList();
        return new MioRegistrySnapshot(
            getCoreName(),
            getMinecraftVersion(),
            getMioApiVersion(),
            System.currentTimeMillis(),
            items,
            blocks,
            entities,
            enchants,
            components,
            channels,
            this.host.getMountedVirtualDataPacks()
        );
    }

    private static final Gson SNAPSHOT_GSON = new GsonBuilder().disableHtmlEscaping().create();

    @Override
    public String createRegistrySnapshotJson() {
        return SNAPSHOT_GSON.toJson(createRegistrySnapshot());
    }

    private final java.util.Map<MioKey, org.lengper.mio.api.registry.MioBlockDefinition> nativeBlockDeclarations =
        new java.util.LinkedHashMap<>();

    public java.util.List<org.lengper.mio.api.registry.MioBlockDefinition> getDeclaredNativeBlocks() {
        return java.util.List.copyOf(this.nativeBlockDeclarations.values());
    }

    public org.lengper.mio.api.MioNativeDeclarations nativeDeclarations() {
        return block -> {
            if (block != null) {
                this.nativeBlockDeclarations.putIfAbsent(block.id(), block);
            }
        };
    }

    @Override
    public MioClientGameplayRegistry getClientGameplayRegistry() {
        return this.clientGameplay;
    }

    private final org.lengper.mio.api.persistence.MioDataAttachmentService dataAttachmentService =
        new org.lengper.mio.runtime.persistence.DefaultMioDataAttachmentService();
    private final org.lengper.mio.api.command.MioCommandRegistry commandRegistry =
        new org.lengper.mio.runtime.command.DefaultMioCommandRegistry();

    @Override
    public org.lengper.mio.api.persistence.MioDataAttachmentService getDataAttachmentService() {
        return this.dataAttachmentService;
    }

    @Override
    public org.lengper.mio.api.command.MioCommandRegistry getCommandRegistry() {
        return this.commandRegistry;
    }

    @Override
    public MioAssetManifest getAssetManifest() {
        return this.assetPacker.getManifest();
    }

    @Override
    public MioClientSyncBundle createClientSyncBundle(final String sessionToken) {
        return new MioClientSyncBundle(
            MioClientProtocol.PROTOCOL_VERSION,
            getCoreName(),
            getMinecraftVersion(),
            sessionToken,
            createRegistrySnapshot(),
            this.assetPacker.getManifest(),
            List.copyOf(this.clientGameplay.getHuds()),
            this.clientGameplay.getKeybindWireDescriptors(),
            List.copyOf(this.clientGameplay.getPredictions())
        );
    }

    public MioServerClientSyncCoordinator getClientSyncCoordinator() {
        return this.clientSyncCoordinator;
    }

    public MioAssetStreamPacker getAssetPacker() {
        return this.assetPacker;
    }

    private void bindAgentClassLoaderIfAttached(final String pluginId, final ClassLoader loader) {
        try {
            final Class<?> bridge = Class.forName("org.lengper.agent.LengPerAgentBridge", false, this.parentClassLoader);
            bridge.getMethod("bindPluginClassLoader", String.class, ClassLoader.class).invoke(null, pluginId, loader);
        } catch (Throwable ignored) {
            // Agent not attached; no-op
        }
    }

    @Override
    public synchronized boolean enablePlugin(final String pluginId) {
        final DefaultMioPluginContainer container = this.containers.get(pluginId);
        if (container == null || container.state() == MioPluginState.ENABLED || container.instance().isEmpty()) {
            return false;
        }
        if (container.state() == MioPluginState.DISABLED) {
            // Re-register content if previously disabled
            this.registries.unfreezeAll();
            try {
                container.instance().get().onRegisterContent(DefaultMioContexts.contentContext(this, container));
                container.setState(MioPluginState.REGISTERED);
            } catch (Throwable t) {
                markFailed(container, "Failed to re-register content on enable", t);
                return false;
            } finally {
                this.registries.freezeAll();
            }
            try {
                container.instance().get().onCommonSetup(DefaultMioContexts.pluginContext(this, container));
            } catch (Throwable t) {
                markFailed(container, "Failed during common setup on enable", t);
                return false;
            }
        }
        return enableContainer(container);
    }

    @Override
    public synchronized boolean disablePlugin(final String pluginId) {
        final DefaultMioPluginContainer container = this.containers.get(pluginId);
        if (container == null || container.state() != MioPluginState.ENABLED) {
            return false;
        }
        try {
            if (container.instance().isPresent()) {
                container.instance().get().onDisable(DefaultMioContexts.pluginContext(this, container));
            }
        } catch (Throwable t) {
            LOGGER.error("Error disabling Mio plugin '{}'", pluginId, t);
        } finally {
            this.scheduler.cancelAll(pluginId);
            this.eventBus.unregisterAll(pluginId);
            this.serviceBus.unregisterAll(pluginId);
            this.networkManager.unregisterAll(pluginId);
            this.clientGameplay.unregisterAll(pluginId);
            this.registries.unregisterAllByOwner(pluginId);
            container.setState(MioPluginState.DISABLED);
            this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.STOPPING));
            LOGGER.info("Disabled Mio plugin '{}'", pluginId);
        }
        return true;
    }

    @Override
    public synchronized MioReloadResult reloadPlugin(final String pluginId) {
        final long start = System.nanoTime();
        final DefaultMioPluginContainer container = this.containers.get(pluginId);
        if (container == null) {
            return new MioReloadResult(List.of(), List.of(), Map.of(pluginId, "Plugin not found"), 0);
        }
        if (!this.config.hotReloadEnabled()) {
            return new MioReloadResult(List.of(), List.of(pluginId), Map.of(), elapsedMs(start));
        }
        // Soft reload if bytecode transformers are present or plugin opts out of hard classloader reload
        if (!container.manifest().hotReloadable() || !Files.isRegularFile(container.sourcePath())) {
            try {
                if (container.instance().isPresent() && container.state() == MioPluginState.ENABLED) {
                    container.instance().get().onReload(DefaultMioContexts.pluginContext(this, container));
                    return new MioReloadResult(List.of(pluginId), List.of(), Map.of(), elapsedMs(start));
                }
                return new MioReloadResult(List.of(), List.of(pluginId), Map.of(), elapsedMs(start));
            } catch (Throwable t) {
                return new MioReloadResult(List.of(), List.of(), Map.of(pluginId, String.valueOf(t.getMessage())), elapsedMs(start));
            }
        }

        // Full hot reload: teardown -> close ClassLoader -> reload JAR -> re-register -> re-enable
        try {
            disablePlugin(pluginId);
            this.transformers.unregisterAll(pluginId);
            this.classLoaderGraph.unregister(pluginId);
            container.closeClassLoaderQuietly();

            final MioManifest newManifest = MioManifestParser.parseFromJar(container.sourcePath());
            if (this.config.strictMinecraftVersionCheck() && !MioVersionGuard.isCompatibleMinecraftVersion(newManifest.mcVersion())) {
                throw new IllegalStateException("Incompatible MC version: " + newManifest.mcVersion());
            }
            container.setManifest(newManifest);
            container.setFailureCause(null);
            container.setLoadedAt(Instant.now());

            final MioClassLoader newLoader = new MioClassLoader(pluginId, container.sourcePath(), this.parentClassLoader, this.classLoaderGraph);
            container.setClassLoader(newLoader);
            this.classLoaderGraph.register(pluginId, newLoader, newManifest.exports());
            bindAgentClassLoaderIfAttached(pluginId, newLoader);

            final MioPlugin freshInstance = instantiateEntrypoint(container);
            container.setInstance(freshInstance);
            container.setState(MioPluginState.LOADED);

            freshInstance.onPreBootstrap(DefaultMioContexts.bootstrapContext(this, container));
            freshInstance.onBootstrap(DefaultMioContexts.bootstrapContext(this, container));
            container.setState(MioPluginState.BOOTSTRAPPED);

            this.registries.unfreezeAll();
            try {
                freshInstance.onRegisterContent(DefaultMioContexts.contentContext(this, container));
                container.setState(MioPluginState.REGISTERED);
            } finally {
                this.registries.freezeAll();
            }

            freshInstance.onCommonSetup(DefaultMioContexts.pluginContext(this, container));
            if (!enableContainer(container)) {
                throw new IllegalStateException(container.failureCause().map(Throwable::getMessage).orElse("Failed to enable"));
            }
            freshInstance.onReload(DefaultMioContexts.pluginContext(this, container));
            this.assetPacker.rebuildFromContainers(List.copyOf(this.containers.values()));
            return new MioReloadResult(List.of(pluginId), List.of(), Map.of(), elapsedMs(start));
        } catch (Throwable t) {
            markFailed(container, "Hot reload failed", t);
            return new MioReloadResult(List.of(), List.of(), Map.of(pluginId, String.valueOf(t.getMessage())), elapsedMs(start));
        }
    }

    @Override
    public synchronized MioReloadResult reloadAll() {
        final long start = System.nanoTime();
        final List<String> reloaded = new ArrayList<>();
        final List<String> skipped = new ArrayList<>();
        final Map<String, String> failed = new LinkedHashMap<>();

        for (final String id : List.copyOf(this.loadOrder)) {
            final MioReloadResult single = reloadPlugin(id);
            reloaded.addAll(single.reloadedPlugins());
            skipped.addAll(single.skippedPlugins());
            failed.putAll(single.failedPlugins());
        }
        return new MioReloadResult(reloaded, skipped, failed, elapsedMs(start));
    }

    private boolean enableContainer(final DefaultMioPluginContainer container) {
        final long begin = System.nanoTime();
        try {
            container.instance().orElseThrow().onEnable(DefaultMioContexts.pluginContext(this, container));
            container.setLastEnableDurationMs(elapsedMs(begin));
            container.setState(MioPluginState.ENABLED);
            this.eventBus.post(new MioPluginLifecycleEvent(container, MioLifecycleStage.SERVER_STARTING));
            LOGGER.info("Enabled Mio plugin '{}' v{} in {}ms",
                container.id(), container.manifest().version(), container.lastEnableDurationMs());
            return true;
        } catch (Throwable t) {
            markFailed(container, "Failed during onEnable", t);
            return false;
        }
    }

    private void discoverPluginJars(final Map<String, MioManifest> manifests, final Map<String, Path> paths) {
        try (Stream<Path> stream = Files.list(this.config.pluginsDirectory())) {
            final List<Path> jars = stream
                .filter(Files::isRegularFile)
                .filter(p -> {
                    final String name = p.getFileName().toString().toLowerCase();
                    return name.endsWith(".jar") || name.endsWith(".mio");
                })
                .sorted()
                .toList();

            for (final Path jar : jars) {
                try {
                    final MioManifest manifest = MioManifestParser.parseFromJar(jar);
                    if (manifests.containsKey(manifest.id())) {
                        LOGGER.warn("Duplicate Mio plugin id '{}' in {} (keeping {})",
                            manifest.id(), jar.getFileName(), paths.get(manifest.id()).getFileName());
                        continue;
                    }
                    manifests.put(manifest.id(), manifest);
                    paths.put(manifest.id(), jar);
                } catch (Throwable t) {
                    LOGGER.error("Failed to read mio.json from '{}': {}", jar.getFileName(), t.getMessage());
                }
            }
        } catch (IOException e) {
            LOGGER.error("Failed to scan Mio plugins directory '{}'", this.config.pluginsDirectory(), e);
        }
    }

    private MioPlugin instantiateEntrypoint(final DefaultMioPluginContainer container) throws Exception {
        final String entrypointName = container.manifest().entrypoint();
        final Class<?> cls = container.classLoader().loadClass(entrypointName);
        if (!MioPlugin.class.isAssignableFrom(cls)) {
            throw new IllegalArgumentException("Entrypoint '" + entrypointName + "' does not implement org.lengper.mio.api.MioPlugin");
        }
        return (MioPlugin) cls.getDeclaredConstructor().newInstance();
    }

    private void markFailed(final DefaultMioPluginContainer container, final String message, final Throwable cause) {
        container.setState(MioPluginState.FAILED);
        container.setFailureCause(cause);
        LOGGER.error("[MioPlugin/{}] {}: {}", container.id(), message, cause.getMessage(), cause);
    }

    private long countByState(final MioPluginState state) {
        return this.containers.values().stream().filter(c -> c.state() == state).count();
    }

    private static void ensureDirectoryExists(final Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            LOGGER.error("Failed to create directory '{}'", dir, e);
        }
    }

    private static long elapsedMs(final long startNano) {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }
}
