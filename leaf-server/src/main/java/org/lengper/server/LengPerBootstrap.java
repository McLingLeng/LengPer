package org.lengper.server;

import io.netty.buffer.ByteBuf;
import net.kyori.adventure.text.Component;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginLoadOrder;
import org.bukkit.plugin.ServicePriority;
import org.dreeam.leaf.config.modules.misc.LengPerMioConfig;
import org.lengper.mio.api.MioEngine;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.client.MioClientProtocol;
import org.lengper.mio.api.event.builtin.MioPlayerJoinEvent;
import org.lengper.mio.api.event.builtin.MioPlayerQuitEvent;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.api.sync.MioAgentStatus;
import org.lengper.mio.runtime.LengPerMioEngine;
import org.lengper.mio.runtime.MioRuntimeConfig;
import org.lengper.mio.runtime.multicore.MioParallelTickScheduler;
import org.lengper.server.compat.UnifiedPluginCompatRouter;
import org.lengper.server.folia.LengPerFoliaBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Map;

/**
 * LengPer 26.2 核心生命周期引导总控：
 * 将自研澪式插件引擎（{@link LengPerMioEngine}）无缝接入 Leaf 26.2 / Paper / Minecraft 26.2 服务端各关键阶段。
 */
public final class LengPerBootstrap {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer");

    private static volatile LengPerMioHost host;
    private static volatile LengPerMioEngine engine;
    private static volatile LengPerBukkitEventBridge eventBridge;
    private static volatile boolean contentHooksInstalled;
    private static volatile long lastServerTick;

    /** 多核多线程底层调度栈：区域并行 Tick 引擎 */
    private static volatile MioParallelTickScheduler parallelScheduler;
    /** 多核多线程底层调度栈：旧插件线程隔离与多核卸载编排桥 */
    private static volatile PaperPluginThreadMarshal threadMarshal;
    /** 多核多线程底层调度栈：Folia 区域/全局/异步调度桥 */
    private static volatile LengPerFoliaBridge foliaBridge;
    /** 多核多线程底层调度栈：四生态统一兼容路由器（Spigot + Paper + Folia + Mio） */
    private static volatile UnifiedPluginCompatRouter compatRouter;

    private LengPerBootstrap() {
    }

    /**
     * 阶段 1：在 {@code LeafConfig.loadConfig()} 完成后调用（Minecraft Bootstrap 之前）。
     */
    public static synchronized void preBootstrap() {
        if (!LengPerMioConfig.enabled) {
            LOGGER.info("LengPer Mio Plugin Engine is disabled in config/leaf-global.yml.");
            return;
        }
        if (engine != null) {
            return;
        }

        final Path pluginsDir = Path.of(LengPerMioConfig.pluginsDirectory);
        final MioRuntimeConfig runtimeConfig = new MioRuntimeConfig(
            pluginsDir,
            LengPerMioConfig.bytecodeTransformEnabled,
            LengPerMioConfig.allowCorePackageTransform,
            LengPerMioConfig.strictMcVersionCheck,
            LengPerMioConfig.bukkitInteropEnabled,
            LengPerMioConfig.modProtocolBridgeEnabled,
            LengPerMioConfig.hotReloadEnabled,
            LengPerMioConfig.debugLogging
        );

        host = new LengPerMioHost();
        engine = new LengPerMioEngine(runtimeConfig, host, LengPerBootstrap.class.getClassLoader());
        host.attachEngine(engine);

        // 多核多线程底层调度栈（阶段 1 创建，早于任何插件启用）：
        // 区域并行 Tick 引擎 → 旧插件线程隔离编排桥 → Folia 桥 → 四生态统一兼容路由器
        final int schedulerWorkers = Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
        parallelScheduler = new MioParallelTickScheduler(schedulerWorkers);
        threadMarshal = new PaperPluginThreadMarshal(parallelScheduler);
        foliaBridge = new LengPerFoliaBridge(parallelScheduler);
        compatRouter = new UnifiedPluginCompatRouter(threadMarshal, foliaBridge);

        final MioAgentStatus agentStatus = engine.getAgentStatus();
        LOGGER.info("==============================================================");
        LOGGER.info("  LengPer Server Core | Pinned Minecraft {} (Leaf 26.2 Base)", MioVersionGuard.PINNED_MC_VERSION);
        LOGGER.info("  Self-Developed Mio Plugin Engine v{} (plugins dir: {})",
            MioVersionGuard.MIO_API_VERSION, pluginsDir.toAbsolutePath());
        LOGGER.info("  Multi-Core Scheduling Foundation: {} workers (region-parallel tick + main-thread budgeted commit + legacy-plugin marshal)",
            schedulerWorkers);
        LOGGER.info("  Pre-Main Agent: {} (AW={}, Mixins={}, Transformed={})",
            agentStatus.attached() ? "ATTACHED v" + agentStatus.agentVersion() : "DETACHED (add -javaagent:lengper-agent.jar to enable NMS bytecode weaving)",
            agentStatus.accessWidenerRules(), agentStatus.declarativeMixinRules(), agentStatus.transformedClassCount());
        LOGGER.info("==============================================================");

        engine.preBootstrap();

        // 原生注册窗口：必须早于 Bootstrap.bootStrap()，否则 Block.BLOCK_STATE_REGISTRY state id 已固化
        NATIVE_UNFREEZER.unfreezeRegistries();
        try {
            for (final var blockDef : engine.getDeclaredNativeBlocks()) {
                NATIVE_UNFREEZER.registerNativeBlock(blockDef);
            }
        } finally {
            NATIVE_UNFREEZER.refreezeRegistries();
        }
    }

    /**
     * 虚拟数据包自动挂载钩子（由 {@code PaperDatapackRegistrar} 构造期调用）。
     */
    public static void discoverMioDataPacks(final DirectoryValidator validator, final Map<String, Pack> discoveredPacks) {
        if (engine == null) {
            return;
        }
        LengPerVirtualDataPackMount.discoverAndMount(validator, discoveredPacks, engine);
    }

    private static final LengPerNativeRegistryUnfreezer NATIVE_UNFREEZER = new LengPerNativeRegistryUnfreezer();

    /**
     * 阶段 2：在 {@code ConfigModule.loadAfterBootstrap()} 完成后调用（Minecraft Bootstrap 之后）。
     */
    public static synchronized void bootstrap() {
        if (engine == null) {
            return;
        }
        // Enforce strict Minecraft 26.2 version lock
        if (LengPerMioConfig.strictMcVersionCheck) {
            final String detected = SharedConstants.getCurrentVersion().id();
            MioVersionGuard.assertPinnedVersion(detected);
        }
        engine.bootstrap();
    }

    /**
     * 阶段 3：在 {@code CraftServer} 构造完成、{@code LeavesProtocolManager.init()} 之后调用。
     */
    public static synchronized void initServer(final CraftServer craftServer) {
        if (engine == null) {
            preBootstrap();
            bootstrap();
        }
        if (engine == null || host == null) {
            return;
        }
        final LengPerCorePlugin corePlugin = new LengPerCorePlugin(craftServer, engine.getPluginsDirectory().toFile());
        host.attachServer(craftServer, corePlugin);
        // 幂等：/reload 重新进入 initServer 时先清掉本核心插件的旧服务，杜绝重复注册
        craftServer.getServicesManager().unregisterAll(corePlugin);
        craftServer.getServicesManager().register(MioEngine.class, engine, corePlugin, ServicePriority.Highest);
        // 四生态统一兼容路由器作为标准 Bukkit 服务接线：
        // 插件经 Bukkit.getServicesManager().load(UnifiedPluginCompatRouter.class) 取得后调用
        // dispatchForPlugin(...)，按自身声明生态（Spigot / Paper / Folia / Mio）自动分流至最安全调度通道
        if (compatRouter != null) {
            craftServer.getServicesManager().register(UnifiedPluginCompatRouter.class, compatRouter, corePlugin, ServicePriority.Normal);
        }

        // Register built-in LengPer 26.2 Client Streaming & Declarative Gameplay Protocol Channels
        engine.getNetwork().registerChannel("lengper", MioKey.lengper("registry_sync"), packet -> {
            final String cmd = packet.payloadAsUtf8().trim();
            if (cmd.isEmpty() || "request".equalsIgnoreCase(cmd) || "sync".equalsIgnoreCase(cmd)) {
                packet.replyUtf8(engine.createRegistrySnapshotJson());
            }
        });
        engine.getNetwork().registerChannel("lengper", MioClientProtocol.CHANNEL_HANDSHAKE, packet ->
            engine.getClientSyncCoordinator().handleHandshakeReply(packet.player(), packet.payload())
        );
        engine.getNetwork().registerChannel("lengper", MioClientProtocol.CHANNEL_ASSET_MANIFEST, packet -> {
            // Downlink-only manifest channel; reserved for future client acknowledgements
        });
        engine.getNetwork().registerChannel("lengper", MioClientProtocol.CHANNEL_ASSET_CHUNK, packet ->
            engine.getClientSyncCoordinator().handleAssetCacheReport(packet.player(), packet.payload())
        );
        engine.getNetwork().registerChannel("lengper", MioClientProtocol.CHANNEL_HUD_DELTA, packet -> {});
        engine.getNetwork().registerChannel("lengper", MioClientProtocol.CHANNEL_FX_EMIT, packet -> {});
        engine.getNetwork().registerChannel("lengper", MioClientProtocol.CHANNEL_KEYBIND_TRIGGER, packet ->
            engine.getClientSyncCoordinator().handleKeybindTrigger(packet.player(), packet.payload())
        );

        // Open content registry phase so all Mio plugins register custom items/blocks/entities/recipes/channels
        engine.registerContent();
    }

    /**
     * 阶段 4 & 5：在 {@code CraftServer#enablePlugins(PluginLoadOrder)} 中与传统 Bukkit/Paper 插件协同调用。
     */
    public static synchronized void onEnablePlugins(final CraftServer craftServer, final PluginLoadOrder loadOrder) {
        if (engine == null || host == null) {
            return;
        }
        if (loadOrder == PluginLoadOrder.STARTUP) {
            engine.commonSetup();
            return;
        }
        if (loadOrder == PluginLoadOrder.POSTWORLD) {
            if (!contentHooksInstalled && host.corePlugin() != null) {
                craftServer.getPluginManager().registerEvents(new LengPerContentListener(engine, host), host.corePlugin());
                craftServer.getPluginManager().registerEvents(host.guiManagerImpl(), host.corePlugin());
                if (LengPerMioConfig.bukkitInteropEnabled) {
                    eventBridge = new LengPerBukkitEventBridge(engine.getEventBus());
                    eventBridge.install();
                }
                contentHooksInstalled = true;
            }
            engine.enableAll();
            host.restoreLoadedWorlds();
            engine.serverStarted();
        }
    }

    /**
     * 主线程每 Tick 回调（由 {@code LeavesProtocolManager.handleTick} 驱动）。
     */
    public static void onServerTick(final long tickCount) {
        lastServerTick = tickCount;
        final LengPerMioEngine eng = engine;
        final LengPerMioHost h = host;
        if (eng == null || h == null) {
            return;
        }
        // ① 多核提交阶段：本 Tick 到期的澪式方块行为按 4x4 区块空间分区入区域计算池
        h.submitDueBlockTicks(tickCount);
        // ② 多核执行阶段（主 Tick 线程 join 等待）：ForkJoinPool 并行计算 →
        //    主线程时间预算内提交世界状态变更 → 转换层排空旧插件回调（保持单核幻觉，杜绝 AsyncCatcher）
        final MioParallelTickScheduler ps = parallelScheduler;
        if (ps != null) {
            ps.tickAndDrain();
            final PaperPluginThreadMarshal pm = threadMarshal;
            if (pm != null) {
                pm.drainMainThreadCallbacks();
            }
        }
        // Enforce exclusive LengPer 26.2 client handshake when configured
        if (LengPerMioConfig.requireLengPerClient && tickCount % 10 == 0) {
            for (final MioPlayerRef expired : eng.getClientSyncCoordinator()
                .findHandshakeTimeouts(tickCount, LengPerMioConfig.clientHandshakeTimeoutTicks)) {
                eng.getClientSyncCoordinator().onPlayerQuit(expired.uniqueId());
                expired.unwrap(Player.class).ifPresent(p -> {
                    if (p.isOnline()) {
                        p.kick(Component.text(LengPerMioConfig.requireClientKickMessage));
                    }
                });
            }
        }
        // ③ 单核阶段：GUI / 实体（Bukkit 包装）/ 周期刷盘，严格主线程
        h.tickMainThreadContent(tickCount);
        eng.tick(tickCount);
    }

    /**
     * 玩家加入时宣布澪式自定义协议通道、发起 LengPer 客户端握手并分发 {@link MioPlayerJoinEvent}。
     */
    public static void onPlayerJoin(final ServerPlayer player) {
        final LengPerMioEngine eng = engine;
        final LengPerMioHost h = host;
        if (eng == null || h == null) {
            return;
        }
        final MioPlayerRef playerRef = LengPerBukkitAdapters.wrapServerPlayer(player, h);
        if (LengPerMioConfig.modProtocolBridgeEnabled) {
            h.announceChannelsToPlayer(player);
            eng.getClientSyncCoordinator().onPlayerJoin(playerRef, lastServerTick, LengPerMioConfig.requireLengPerClient);
        }
        eng.getEventBus().post(new MioPlayerJoinEvent(playerRef));
    }

    /**
     * 玩家退出时清理同步会话并分发 {@link MioPlayerQuitEvent}。
     */
    public static void onPlayerQuit(final ServerPlayer player) {
        final LengPerMioEngine eng = engine;
        final LengPerMioHost h = host;
        if (eng == null || h == null) {
            return;
        }
        eng.getClientSyncCoordinator().onPlayerQuit(player.getUUID());
        eng.getEventBus().post(new MioPlayerQuitEvent(LengPerBukkitAdapters.wrapServerPlayer(player, h)));
    }

    /**
     * 接收并路由来自客户端的自定义载荷包（由 {@code LeavesProtocolManager.handleBytebuf} 桥接调用）。
     */
    public static boolean onCustomPayload(final ServerPlayer player, final Identifier identifier, final ByteBuf buf) {
        final LengPerMioEngine eng = engine;
        final LengPerMioHost h = host;
        if (eng == null || h == null || player == null || !LengPerMioConfig.modProtocolBridgeEnabled) {
            return false;
        }
        final MioKey channelId = MioKey.of(identifier.getNamespace(), identifier.getPath());
        if (eng.getNetwork().getChannel(channelId).isEmpty()) {
            return false;
        }
        final byte[] payload = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), payload);
        return eng.getNetwork().dispatchInbound(channelId, LengPerBukkitAdapters.wrapServerPlayer(player, h), payload);
    }

    /**
     * 数据包重载回调。
     */
    public static void onDataPackReload() {
        final LengPerMioEngine eng = engine;
        if (eng != null) {
            LOGGER.info("DataPack reloaded; LengPer Mio Engine retains {} active custom entries.",
                eng.getRegistries().items().size() + eng.getRegistries().blocks().size() + eng.getRegistries().recipes().size());
        }
    }

    /**
     * 服务端 {@code /reload} 回调。
     */
    public static void onServerReload() {
        final LengPerMioEngine eng = engine;
        if (eng != null) {
            eng.reloadAll();
        }
    }

    /**
     * 停服/卸载所有插件时刷盘所有自定义方块并关闭澪式插件引擎。
     */
    public static synchronized void onDisablePlugins() {
        if (host != null) {
            host.flushAllChunks();
        }
        if (engine != null) {
            engine.shutdown();
            engine = null;
        }
        // 关闭底层多核调度栈（先停并行引擎，再释放全部引用）
        final MioParallelTickScheduler ps = parallelScheduler;
        if (ps != null) {
            ps.close();
        }
        parallelScheduler = null;
        threadMarshal = null;
        foliaBridge = null;
        compatRouter = null;
        // 撤销本核心插件注册的全部 Bukkit 服务（MioEngine / UnifiedPluginCompatRouter）
        if (host != null && host.corePlugin() != null && host.server() != null) {
            host.server().getServicesManager().unregisterAll(host.corePlugin());
        }
        host = null;
        eventBridge = null;
        contentHooksInstalled = false;
    }

    /** 底层区域并行 Tick 引擎（未启用 Mio 引擎时为 {@code null}）。 */
    public static MioParallelTickScheduler getParallelScheduler() {
        return parallelScheduler;
    }

    /** 旧插件线程隔离与多核卸载编排桥（未启用 Mio 引擎时为 {@code null}）。 */
    public static PaperPluginThreadMarshal getThreadMarshal() {
        return threadMarshal;
    }

    /** Folia 区域/全局/异步调度桥（未启用 Mio 引擎时为 {@code null}）。 */
    public static LengPerFoliaBridge getFoliaBridge() {
        return foliaBridge;
    }

    /** 四生态统一兼容路由器（未启用 Mio 引擎时为 {@code null}）。 */
    public static UnifiedPluginCompatRouter getCompatRouter() {
        return compatRouter;
    }

    public static MioEngine getEngine() {
        if (engine == null) {
            throw new IllegalStateException("LengPer MioEngine has not been initialized");
        }
        return engine;
    }

    public static LengPerMioHost getHost() {
        return host;
    }
}
