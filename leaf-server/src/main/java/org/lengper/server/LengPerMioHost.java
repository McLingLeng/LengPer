package org.lengper.server;

import io.papermc.paper.plugin.entrypoint.classloader.group.PaperPluginClassLoaderStorage;
import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import io.papermc.paper.plugin.provider.classloader.PaperClassLoaderStorage;
import net.kyori.adventure.text.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.leavesmc.leaves.protocol.core.ProtocolUtils;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.capability.MioCapability;
import org.lengper.mio.api.capability.MioDirection;
import org.lengper.mio.api.gui.MioGuiManager;
import org.lengper.mio.api.registry.MioBlockContext;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioBlockPos;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.api.registry.MioRecipeDefinition;
import org.lengper.mio.api.service.MioServicePriority;
import org.lengper.mio.runtime.LengPerMioEngine;
import org.lengper.mio.runtime.MioServerHost;
import org.lengper.mio.runtime.multicore.MioParallelTickScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LengPer (Leaf 26.2) 服务端宿主实现：
 * 将自研澪式插件引擎的物品、方块（含区块 PDC 持久化）、实体（含自动重追踪）、配方、Capability、
 * 机器容器 GUI、网络协议、服务与类加载体系完整绑定至 Minecraft 26.2 / Paper / Leaf 运行时。
 */
public final class LengPerMioHost implements MioServerHost {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Host");

    public static final NamespacedKey PDC_MIO_ITEM_ID = new NamespacedKey("lengper", "mio_item_id");
    public static final NamespacedKey PDC_MIO_BLOCK_ID = new NamespacedKey("lengper", "mio_block_id");
    public static final NamespacedKey PDC_MIO_ENTITY_ID = new NamespacedKey("lengper", "mio_entity_id");

    private volatile CraftServer server;
    private volatile LengPerCorePlugin corePlugin;
    private volatile LengPerMioEngine engine;
    private final LengPerGuiManager guiManager = new LengPerGuiManager(this);

    /** 已加载区块内的澪式自定义方块实例表（坐标 -> 运行时状态） */
    private final Map<MioBlockPos, PlacedMioBlock> placedBlocks = new ConcurrentHashMap<>();
    /** 按区块索引的活动方块坐标集合，确保卸载区块零 TPS 消耗且原子持久化 */
    private final Map<LengPerChunkPersistence.ChunkCoord, Set<MioBlockPos>> chunkBlockIndex = new ConcurrentHashMap<>();
    /** 追踪中的已加载澪式自定义实体（实体 UUID -> 自定义实体 ID） */
    private final Map<UUID, MioKey> trackedEntities = new ConcurrentHashMap<>();
    /** 在 CraftServer 就绪前暂存的配方注册队列 */
    private final List<MioRecipeDefinition> pendingRecipes = new ArrayList<>();
    /** 已向 Bukkit 注册的配方键 */
    private final Set<NamespacedKey> activeRecipeKeys = ConcurrentHashMap.newKeySet();

    public record PlacedMioBlock(MioKey blockId, Map<String, Object> blockEntityData) {
    }

    public void attachEngine(final LengPerMioEngine engine) {
        this.engine = engine;
    }

    public void attachServer(final CraftServer server, final LengPerCorePlugin corePlugin) {
        this.server = server;
        this.corePlugin = corePlugin;
        flushPendingRecipes();
    }

    public CraftServer server() {
        return this.server;
    }

    public LengPerCorePlugin corePlugin() {
        return this.corePlugin;
    }

    public LengPerGuiManager guiManagerImpl() {
        return this.guiManager;
    }

    public PlacedMioBlock getPlacedBlock(final MioBlockPos pos) {
        return this.placedBlocks.get(pos);
    }

    public void putPlacedBlock(final MioBlockPos pos, final MioKey blockId, final Map<String, Object> data) {
        this.placedBlocks.put(pos, new PlacedMioBlock(blockId, data));
        final LengPerChunkPersistence.ChunkCoord cc = LengPerChunkPersistence.ChunkCoord.fromBlockPos(pos);
        this.chunkBlockIndex.computeIfAbsent(cc, ignored -> ConcurrentHashMap.newKeySet()).add(pos);
        persistChunkForPos(pos);
    }

    public PlacedMioBlock removePlacedBlock(final MioBlockPos pos) {
        final PlacedMioBlock removed = this.placedBlocks.remove(pos);
        if (removed != null) {
            final LengPerChunkPersistence.ChunkCoord cc = LengPerChunkPersistence.ChunkCoord.fromBlockPos(pos);
            final Set<MioBlockPos> set = this.chunkBlockIndex.get(cc);
            if (set != null) {
                set.remove(pos);
                if (set.isEmpty()) {
                    this.chunkBlockIndex.remove(cc, set);
                }
            }
            persistChunkForPos(pos);
        }
        return removed;
    }

    /**
     * 活塞推动自定义方块时原子迁移坐标与 Chunk PDC（支持跨区块边界推动）。
     */
    public void movePlacedBlock(final MioBlockPos oldPos, final MioBlockPos newPos) {
        final PlacedMioBlock existing = removePlacedBlock(oldPos);
        if (existing != null) {
            putPlacedBlock(newPos, existing.blockId(), existing.blockEntityData());
        }
    }

    /**
     * 区块加载时从 Chunk PDC 恢复该区块内全部自定义方块到活动 Tick 内存。
     */
    public void loadChunkBlocks(final Chunk chunk) {
        final Map<MioBlockPos, PlacedMioBlock> restored = LengPerChunkPersistence.loadChunkBlocks(chunk);
        if (restored.isEmpty()) {
            return;
        }
        final LengPerChunkPersistence.ChunkCoord cc = LengPerChunkPersistence.ChunkCoord.of(chunk);
        final Set<MioBlockPos> set = this.chunkBlockIndex.computeIfAbsent(cc, ignored -> ConcurrentHashMap.newKeySet());
        for (final Map.Entry<MioBlockPos, PlacedMioBlock> entry : restored.entrySet()) {
            this.placedBlocks.put(entry.getKey(), entry.getValue());
            set.add(entry.getKey());
        }
    }

    /**
     * 区块卸载时将最新 BlockEntity 状态刷盘回 Chunk PDC，并移出活动 Tick 集合（卸载区块零 TPS 消耗）。
     */
    public void unloadChunkBlocks(final Chunk chunk) {
        final LengPerChunkPersistence.ChunkCoord cc = LengPerChunkPersistence.ChunkCoord.of(chunk);
        final Set<MioBlockPos> set = this.chunkBlockIndex.remove(cc);
        if (set == null || set.isEmpty()) {
            return;
        }
        final Map<MioBlockPos, PlacedMioBlock> snapshot = new LinkedHashMap<>();
        for (final MioBlockPos pos : set) {
            final PlacedMioBlock block = this.placedBlocks.remove(pos);
            if (block != null) {
                snapshot.put(pos, block);
            }
        }
        LengPerChunkPersistence.saveChunkBlocks(chunk, snapshot);
    }

    /**
     * 停服或世界保存时将所有已加载区块的自定义方块状态刷盘持久化。
     */
    public void flushAllChunks() {
        if (this.server == null) {
            return;
        }
        for (final Map.Entry<LengPerChunkPersistence.ChunkCoord, Set<MioBlockPos>> entry : this.chunkBlockIndex.entrySet()) {
            final LengPerChunkPersistence.ChunkCoord cc = entry.getKey();
            final World world = this.server.getWorld(cc.worldName());
            if (world == null || !world.isChunkLoaded(cc.chunkX(), cc.chunkZ())) {
                continue;
            }
            final Map<MioBlockPos, PlacedMioBlock> snapshot = new LinkedHashMap<>();
            for (final MioBlockPos pos : entry.getValue()) {
                final PlacedMioBlock b = this.placedBlocks.get(pos);
                if (b != null) {
                    snapshot.put(pos, b);
                }
            }
            LengPerChunkPersistence.saveChunkBlocks(world.getChunkAt(cc.chunkX(), cc.chunkZ()), snapshot);
        }
    }

    /**
     * 将澪式插件区域任务提交至 {@link LengPerBootstrap} 底层多核区域计算池
     * （4x4 区块空间分区并行计算 + 主线程预算内提交）；调度栈未激活时返回 {@code false} 由调用方降级。
     */
    @Override
    public boolean submitRegionTask(final int chunkX, final int chunkZ, final Runnable task) {
        final MioParallelTickScheduler scheduler = LengPerBootstrap.getParallelScheduler();
        if (scheduler == null || task == null) {
            return false;
        }
        scheduler.submitRegionTask(chunkX, chunkZ, task);
        return true;
    }

    /**
     * 扫描服务端已加载的所有世界区块与实体，恢复重启前的自定义方块与自定义实体（开服 POSTWORLD 时调用）。
     */
    public void restoreLoadedWorlds() {
        if (this.server == null) {
            return;
        }
        int restoredBlocks = 0;
        int restoredEntities = 0;
        for (final World world : this.server.getWorlds()) {
            for (final Chunk chunk : world.getLoadedChunks()) {
                final int before = this.placedBlocks.size();
                loadChunkBlocks(chunk);
                restoredBlocks += (this.placedBlocks.size() - before);
            }
            restoredEntities += retrackEntities(world.getEntities());
        }
        if (restoredBlocks > 0 || restoredEntities > 0) {
            LOGGER.info("Restored {} persisted Mio blocks and {} Mio entities from loaded chunks.", restoredBlocks, restoredEntities);
        }
    }

    /**
     * 根据实体 PDC {@code lengper:mio_entity_id} 自动恢复追踪列表。
     */
    public int retrackEntities(final Collection<Entity> entities) {
        int count = 0;
        for (final Entity entity : entities) {
            final String raw = entity.getPersistentDataContainer().get(PDC_MIO_ENTITY_ID, PersistentDataType.STRING);
            if (raw != null && !raw.isBlank()) {
                this.trackedEntities.put(entity.getUniqueId(), MioKey.parse(raw));
                count++;
            }
        }
        return count;
    }

    public void untrackEntities(final Collection<Entity> entities) {
        for (final Entity entity : entities) {
            this.trackedEntities.remove(entity.getUniqueId());
        }
    }

    /**
     * 跨插件按朝向查询任意自定义方块的 Capability（能量/流体/物品管道互通核心）。
     */
    public <T> Optional<T> getBlockCapability(final MioBlockPos pos, final MioCapability<T> capability, final MioDirection side) {
        if (this.engine == null) {
            return Optional.empty();
        }
        final PlacedMioBlock placed = this.placedBlocks.get(pos);
        if (placed == null) {
            return Optional.empty();
        }
        return this.engine.getRegistries().blocks().get(placed.blockId())
            .flatMap(def -> def.capabilityProvider().getCapability(capability, side, placed.blockEntityData()));
    }

    public Map<MioBlockPos, PlacedMioBlock> placedBlocks() {
        return this.placedBlocks;
    }

    public void trackEntity(final UUID entityId, final MioKey mioEntityId) {
        this.trackedEntities.put(entityId, mioEntityId);
    }

    public void untrackEntity(final UUID entityId) {
        this.trackedEntities.remove(entityId);
    }

    public Optional<MioKey> getTrackedEntityType(final UUID entityId) {
        return Optional.ofNullable(this.trackedEntities.get(entityId));
    }

    private void persistChunkForPos(final MioBlockPos pos) {
        if (this.server == null) {
            return;
        }
        final World world = this.server.getWorld(pos.worldName());
        final Chunk chunk = LengPerChunkPersistence.resolveLoadedChunk(world, pos);
        if (chunk == null) {
            return;
        }
        final LengPerChunkPersistence.ChunkCoord cc = LengPerChunkPersistence.ChunkCoord.of(chunk);
        final Set<MioBlockPos> set = this.chunkBlockIndex.get(cc);
        final Map<MioBlockPos, PlacedMioBlock> snapshot = new LinkedHashMap<>();
        if (set != null) {
            for (final MioBlockPos p : set) {
                final PlacedMioBlock b = this.placedBlocks.get(p);
                if (b != null) {
                    snapshot.put(p, b);
                }
            }
        }
        LengPerChunkPersistence.saveChunkBlocks(chunk, snapshot);
    }

    /**
     * 在世界中生成自定义澪式实体，自动写入 PDC 标识并设置属性与触发 {@code onSpawn}。
     */
    public Optional<Entity> spawnCustomEntity(final World world, final org.bukkit.Location location, final MioKey entityId) {
        if (this.engine == null) {
            return Optional.empty();
        }
        final Optional<MioEntityDefinition> defOpt = this.engine.getRegistries().entities().get(entityId);
        if (defOpt.isEmpty()) {
            return Optional.empty();
        }
        final MioEntityDefinition def = defOpt.get();
        final EntityType bukkitType;
        try {
            bukkitType = EntityType.valueOf(def.baseEntityType().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            LOGGER.warn("Unknown base entity type '{}' for Mio entity '{}'", def.baseEntityType(), entityId);
            return Optional.empty();
        }
        final Entity spawned = world.spawnEntity(location, bukkitType);
        spawned.getPersistentDataContainer().set(PDC_MIO_ENTITY_ID, PersistentDataType.STRING, entityId.asString());
        spawned.customName(Component.text(def.displayName()));
        spawned.setCustomNameVisible(true);
        for (final String tag : def.persistentTags()) {
            spawned.addScoreboardTag(tag);
        }
        if (spawned instanceof LivingEntity living) {
            final AttributeInstance maxHealthAttr = living.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealthAttr != null) {
                maxHealthAttr.setBaseValue(def.maxHealth());
            }
            living.setHealth(Math.min(def.maxHealth(), living.getHealth()));
            final AttributeInstance speedAttr = living.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speedAttr != null) {
                speedAttr.setBaseValue(def.movementSpeed());
            }
            final AttributeInstance damageAttr = living.getAttribute(Attribute.ATTACK_DAMAGE);
            if (damageAttr != null) {
                damageAttr.setBaseValue(def.attackDamage());
            }
        }
        this.trackedEntities.put(spawned.getUniqueId(), entityId);
        def.behavior().onSpawn(LengPerBukkitAdapters.wrapEntity(spawned));
        return Optional.of(spawned);
    }

    /**
     * 每 Tick 驱动所有已加载区块内的可 Tick 自定义方块、自定义实体与机器容器 GUI 刷新。
     */
    /**
     * 多核提交阶段：将本 Tick 到期的可 tick 澪式方块行为按 4x4 区块空间分区
     * 提交至底层区域并行计算池（经 {@link #submitRegionTask} → {@link LengPerBootstrap#getParallelScheduler()}），
     * 在本 Tick 的并行计算阶段由主线程 join 执行；宿主调度栈未激活时降级为主线程内联执行。
     */
    public void submitDueBlockTicks(final long tickCount) {
        if (this.engine == null || this.server == null) {
            return;
        }
        for (final Map.Entry<MioBlockPos, PlacedMioBlock> entry : this.placedBlocks.entrySet()) {
            final MioBlockPos pos = entry.getKey();
            final PlacedMioBlock placed = entry.getValue();
            final Optional<MioBlockDefinition> defOpt = this.engine.getRegistries().blocks().get(placed.blockId());
            if (defOpt.isEmpty()) {
                continue;
            }
            final MioBlockDefinition def = defOpt.get();
            if (!def.isTickable() || tickCount % def.tickInterval() != 0) {
                continue;
            }
            final Runnable behaviorTick = () -> {
                try {
                    def.behavior().onTick(new MioBlockContext(
                        placed.blockId(),
                        pos,
                        Optional.empty(),
                        placed.blockEntityData(),
                        tickCount
                    ));
                } catch (final Throwable t) {
                    // 单方块行为异常隔离：不得中断区域并行阶段，更不得炸穿主 Tick 循环
                    LOGGER.error("Error ticking Mio block '{}' at {}", placed.blockId(), pos.encode(), t);
                }
            };
            // 区域坐标 = 区块坐标（block >> 4），与 MioParallelTickScheduler.regionKey 的 4x4 区块分区对齐
            if (!this.submitRegionTask(pos.x() >> 4, pos.z() >> 4, behaviorTick)) {
                behaviorTick.run();
            }
        }
    }

    /**
     * 单核主线程阶段：机器 GUI 会话刷新、自定义实体 Tick（Bukkit 实体包装必须主线程）、
     * 周期性 Chunk PDC 刷盘——严格保持单核语义；与多核阶段经主线程 join 隔离，杜绝数据竞争。
     */
    public void tickMainThreadContent(final long tickCount) {
        if (this.engine == null || this.server == null) {
            return;
        }
        this.guiManager.tickSessions(tickCount);

        // Periodic background Chunk PDC sync every 200 ticks (10 seconds) so mutated BlockEntity data stays durable even on abrupt power loss
        if (tickCount > 0 && tickCount % 200 == 0 && !this.placedBlocks.isEmpty()) {
            flushAllChunks();
        }

        for (final Map.Entry<UUID, MioKey> entry : this.trackedEntities.entrySet()) {
            final Entity entity = Bukkit.getEntity(entry.getKey());
            if (entity == null || !entity.isValid() || entity.isDead()) {
                if (entity != null && entity.isDead()) {
                    this.trackedEntities.remove(entry.getKey());
                }
                continue;
            }
            final Optional<MioEntityDefinition> defOpt = this.engine.getRegistries().entities().get(entry.getValue());
            if (defOpt.isEmpty()) {
                continue;
            }
            final MioEntityDefinition def = defOpt.get();
            if (def.tickInterval() > 0 && tickCount % def.tickInterval() == 0) {
                try {
                    def.behavior().onTick(LengPerBukkitAdapters.wrapEntity(entity), tickCount);
                } catch (Throwable t) {
                    LOGGER.error("Error ticking Mio entity '{}' ({})", entry.getValue(), entry.getKey(), t);
                }
            }
        }
    }

    /**
     * 向刚加入的玩家广播已注册的澪式自定义网络通道（含内置 {@code lengper:registry_sync}）。
     */
    public void announceChannelsToPlayer(final ServerPlayer player) {
        if (this.engine == null) {
            return;
        }
        final Set<MioKey> ids = this.engine.getNetwork().getRegisteredChannelIds();
        if (ids.isEmpty()) {
            return;
        }
        ProtocolUtils.sendBytebufPacket(player, Identifier.fromNamespaceAndPath("minecraft", "register"), buf -> {
            boolean first = true;
            for (final MioKey channel : ids) {
                if (!first) {
                    buf.writeByte(0);
                }
                buf.writeBytes(channel.asString().getBytes(StandardCharsets.US_ASCII));
                first = false;
            }
        });
    }

    // ==================== MioServerHost SPI ====================

    @Override
    public MioGuiManager getGuiManager() {
        return this.guiManager;
    }

    @Override
    public List<String> getMountedVirtualDataPacks() {
        return LengPerVirtualDataPackMount.getMountedPackIds();
    }

    @Override
    public boolean isBukkitPluginPresent(final String pluginName) {
        return this.server != null && this.server.getPluginManager().getPlugin(pluginName) != null;
    }

    @Override
    public Set<String> getBukkitPluginNames() {
        if (this.server == null) {
            return Set.of();
        }
        final Set<String> names = new LinkedHashSet<>();
        for (final Plugin plugin : this.server.getPluginManager().getPlugins()) {
            names.add(plugin.getName());
        }
        return Set.copyOf(names);
    }

    @Override
    public Optional<Object> getBukkitPlugin(final String pluginName) {
        if (this.server == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(this.server.getPluginManager().getPlugin(pluginName));
    }

    @Override
    public Set<String> getActiveModProtocolNamespaces() {
        final Set<String> namespaces = new LinkedHashSet<>();
        namespaces.add("lengper");
        if (this.engine != null) {
            for (final MioKey key : this.engine.getNetwork().getRegisteredChannelIds()) {
                namespaces.add(key.namespace());
            }
        }
        namespaces.add("leaves");
        namespaces.add("leaf");
        return Set.copyOf(namespaces);
    }

    @Override
    public Optional<Class<?>> resolveHostSharedClass(final String className) {
        try {
            return Optional.of(Class.forName(className, false, LengPerMioHost.class.getClassLoader()));
        } catch (ClassNotFoundException ignored) {
            // Fall through to Paper's global plugin classloader storage
        }
        try {
            final PaperClassLoaderStorage storage = PaperClassLoaderStorage.instance();
            if (storage instanceof PaperPluginClassLoaderStorage paperStorage) {
                for (final ConfiguredPluginClassLoader loader : paperStorage.getGlobalGroup().getClassLoaders()) {
                    try {
                        final Class<?> found = loader.loadClass(className, true, false, true);
                        if (found != null) {
                            return Optional.of(found);
                        }
                    } catch (ClassNotFoundException ignored) {
                        // continue searching
                    }
                }
            }
        } catch (Throwable ignored) {
            // Storage may not be initialized during early pre-bootstrap
        }
        return Optional.empty();
    }

    @Override
    public <T> void onServiceRegistered(
        final String ownerPluginId,
        final Class<T> serviceType,
        final T provider,
        final MioServicePriority priority
    ) {
        if (this.server == null || this.corePlugin == null) {
            return;
        }
        this.server.getServicesManager().register(serviceType, provider, this.corePlugin, mapPriority(priority));
    }

    @Override
    public void onServiceUnregistered(final String ownerPluginId, final Class<?> serviceType) {
        if (this.server == null || this.corePlugin == null) {
            return;
        }
        this.server.getServicesManager().getRegistrations(serviceType).stream()
            .filter(r -> r.getPlugin() == this.corePlugin)
            .forEach(r -> this.server.getServicesManager().unregister(serviceType, r.getProvider()));
    }

    @Override
    public <T> Optional<T> lookupHostService(final Class<T> serviceType) {
        if (this.server == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(this.server.getServicesManager().load(serviceType));
    }

    @Override
    public void onRecipeRegistered(final String ownerPluginId, final MioRecipeDefinition recipe) {
        if (this.server == null) {
            synchronized (this.pendingRecipes) {
                this.pendingRecipes.add(recipe);
            }
            return;
        }
        registerBukkitRecipe(recipe);
    }

    @Override
    public void onRecipeUnregistered(final MioKey recipeId) {
        if (this.server == null) {
            return;
        }
        final NamespacedKey nk = new NamespacedKey(recipeId.namespace(), recipeId.path());
        if (this.activeRecipeKeys.remove(nk)) {
            this.server.removeRecipe(nk);
        }
    }

    @Override
    public void sendCustomPayload(final MioPlayerRef player, final MioKey channelId, final byte[] payload) {
        player.sendCustomPayload(channelId, payload);
    }

    @Override
    public void broadcastCustomPayload(final MioKey channelId, final byte[] payload) {
        if (this.server == null) {
            return;
        }
        final Identifier id = Identifier.fromNamespaceAndPath(channelId.namespace(), channelId.path());
        final byte[] bytes = payload == null ? new byte[0] : payload;
        for (final Player player : this.server.getOnlinePlayers()) {
            if (player instanceof CraftPlayer craftPlayer) {
                ProtocolUtils.sendBytebufPacket(craftPlayer.getHandle(), id, buf -> buf.writeBytes(bytes));
            }
        }
    }

    @Override
    public Optional<Object> createNativeItemStack(final MioKey itemId, final int amount) {
        if (this.engine == null) {
            return Optional.empty();
        }
        final Optional<MioItemDefinition> itemOpt = this.engine.getRegistries().items().get(itemId);
        if (itemOpt.isEmpty()) {
            return Optional.empty();
        }
        final MioItemDefinition def = itemOpt.get();
        Material material = Material.matchMaterial(def.baseMaterial());
        if (material == null) {
            material = Material.PAPER;
        }
        final ItemStack stack = new ItemStack(material, Math.max(1, amount));
        final ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.customName(Component.text(def.displayName()));
            if (!def.lore().isEmpty()) {
                final List<Component> loreComponents = new ArrayList<>(def.lore().size());
                for (final String line : def.lore()) {
                    loreComponents.add(Component.text(line));
                }
                meta.lore(loreComponents);
            }
            if (def.customModelData() > 0) {
                meta.setCustomModelData(def.customModelData());
            }
            if (def.maxStackSize() > 0 && def.maxStackSize() <= 99) {
                meta.setMaxStackSize(def.maxStackSize());
            }
            meta.getPersistentDataContainer().set(PDC_MIO_ITEM_ID, PersistentDataType.STRING, def.id().asString());
            if (this.engine.getRegistries().blocks().contains(def.id())) {
                meta.getPersistentDataContainer().set(PDC_MIO_BLOCK_ID, PersistentDataType.STRING, def.id().asString());
            }
            stack.setItemMeta(meta);
        }
        return Optional.of(stack);
    }

    @Override
    public Optional<MioKey> identifyNativeItemStack(final Object nativeItemStack) {
        if (!(nativeItemStack instanceof ItemStack stack) || !stack.hasItemMeta()) {
            return Optional.empty();
        }
        final ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return Optional.empty();
        }
        final PersistentDataContainer pdc = meta.getPersistentDataContainer();
        final String raw = pdc.get(PDC_MIO_ITEM_ID, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(MioKey.parse(raw));
    }

    private void flushPendingRecipes() {
        final List<MioRecipeDefinition> copy;
        synchronized (this.pendingRecipes) {
            copy = new ArrayList<>(this.pendingRecipes);
            this.pendingRecipes.clear();
        }
        for (final MioRecipeDefinition recipe : copy) {
            registerBukkitRecipe(recipe);
        }
    }

    private void registerBukkitRecipe(final MioRecipeDefinition def) {
        final Optional<ItemStack> resultOpt = resolveItemStack(def.resultItem(), def.resultAmount());
        if (resultOpt.isEmpty()) {
            LOGGER.warn("Cannot register Mio recipe '{}': unknown result item '{}'", def.id(), def.resultItem());
            return;
        }
        final NamespacedKey key = new NamespacedKey(def.id().namespace(), def.id().path());
        this.server.removeRecipe(key);

        try {
            switch (def.type()) {
                case SHAPED -> {
                    final ShapedRecipe shaped = new ShapedRecipe(key, resultOpt.get());
                    shaped.shape(def.shape().toArray(new String[0]));
                    for (final Map.Entry<Character, MioKey> ing : def.shapedIngredients().entrySet()) {
                        final Optional<RecipeChoice> choice = resolveRecipeChoice(ing.getValue());
                        if (choice.isEmpty()) {
                            LOGGER.warn("Skipping Mio recipe '{}': unknown ingredient '{}'", def.id(), ing.getValue());
                            return;
                        }
                        shaped.setIngredient(ing.getKey(), choice.get());
                    }
                    this.server.addRecipe(shaped);
                    this.activeRecipeKeys.add(key);
                }
                case SHAPELESS -> {
                    final ShapelessRecipe shapeless = new ShapelessRecipe(key, resultOpt.get());
                    for (final MioKey ingKey : def.shapelessIngredients()) {
                        final Optional<RecipeChoice> choice = resolveRecipeChoice(ingKey);
                        if (choice.isEmpty()) {
                            LOGGER.warn("Skipping Mio recipe '{}': unknown ingredient '{}'", def.id(), ingKey);
                            return;
                        }
                        shapeless.addIngredient(choice.get());
                    }
                    this.server.addRecipe(shapeless);
                    this.activeRecipeKeys.add(key);
                }
                case SMELTING -> {
                    if (def.shapelessIngredients().isEmpty()) return;
                    final Optional<RecipeChoice> input = resolveRecipeChoice(def.shapelessIngredients().getFirst());
                    if (input.isEmpty()) return;
                    this.server.addRecipe(new FurnaceRecipe(key, resultOpt.get(), input.get(), def.experience(), def.cookingTimeTicks()));
                    this.activeRecipeKeys.add(key);
                }
                case BLASTING -> {
                    if (def.shapelessIngredients().isEmpty()) return;
                    final Optional<RecipeChoice> input = resolveRecipeChoice(def.shapelessIngredients().getFirst());
                    if (input.isEmpty()) return;
                    this.server.addRecipe(new BlastingRecipe(key, resultOpt.get(), input.get(), def.experience(), def.cookingTimeTicks()));
                    this.activeRecipeKeys.add(key);
                }
                case SMITHING -> LOGGER.debug("Smithing Mio recipe '{}' indexed in MioRegistry", def.id());
            }
        } catch (Throwable t) {
            LOGGER.error("Failed to register Bukkit recipe for Mio recipe '{}'", def.id(), t);
        }
    }

    private Optional<ItemStack> resolveItemStack(final MioKey key, final int amount) {
        if ("minecraft".equals(key.namespace())) {
            final Material mat = Material.matchMaterial(key.path());
            return mat == null ? Optional.empty() : Optional.of(new ItemStack(mat, amount));
        }
        return createNativeItemStack(key, amount)
            .filter(ItemStack.class::isInstance)
            .map(ItemStack.class::cast);
    }

    private Optional<RecipeChoice> resolveRecipeChoice(final MioKey key) {
        if ("minecraft".equals(key.namespace())) {
            final Material mat = Material.matchMaterial(key.path());
            return mat == null ? Optional.empty() : Optional.of(new RecipeChoice.MaterialChoice(mat));
        }
        return createNativeItemStack(key, 1)
            .filter(ItemStack.class::isInstance)
            .map(ItemStack.class::cast)
            .map(RecipeChoice.ExactChoice::new);
    }

    private static ServicePriority mapPriority(final MioServicePriority priority) {
        return switch (priority) {
            case LOWEST -> ServicePriority.Lowest;
            case LOW -> ServicePriority.Low;
            case NORMAL -> ServicePriority.Normal;
            case HIGH -> ServicePriority.High;
            case HIGHEST -> ServicePriority.Highest;
        };
    }
}
