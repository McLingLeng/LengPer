package org.lengper.server;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.event.builtin.MioCustomBlockBreakEvent;
import org.lengper.mio.api.event.builtin.MioCustomBlockInteractEvent;
import org.lengper.mio.api.event.builtin.MioCustomBlockPlaceEvent;
import org.lengper.mio.api.event.builtin.MioCustomItemUseEvent;
import org.lengper.mio.api.registry.MioBlockContext;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioBlockPos;
import org.lengper.mio.api.registry.MioItemContext;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.runtime.LengPerMioEngine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LengPer 类模组内容运行时监听器：
 * <ol>
 *   <li>将物品交互、方块放置/破坏/右键、实体战斗/交互分发至对应自研澪式插件行为与事件总线；</li>
 *   <li>监听区块与实体加载/卸载，实现 Chunk PDC 原子持久化与零闲置 Tick 开销；</li>
 *   <li>完整保护自定义方块免受活塞推拉错位、爆炸丢失掉落、火焰烧毁、融化及末影人搬运破坏。</li>
 * </ol>
 */
public final class LengPerContentListener implements Listener {

    private final LengPerMioEngine engine;
    private final LengPerMioHost host;

    public LengPerContentListener(final LengPerMioEngine engine, final LengPerMioHost host) {
        this.engine = engine;
        this.host = host;
    }

    // ==================== 区块持久化与实体重追踪 ====================

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(final ChunkLoadEvent event) {
        this.host.loadChunkBlocks(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(final ChunkUnloadEvent event) {
        this.host.unloadChunkBlocks(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(final EntitiesLoadEvent event) {
        this.host.retrackEntities(event.getEntities());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesUnload(final EntitiesUnloadEvent event) {
        this.host.untrackEntities(event.getEntities());
    }

    // ==================== 世界物理保护（活塞 / 爆炸 / 燃烧 / 末影人） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(final BlockPistonExtendEvent event) {
        if (!handlePistonMove(event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(final BlockPistonRetractEvent event) {
        if (!handlePistonMove(event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    private boolean handlePistonMove(final List<Block> blocks, final BlockFace dir) {
        final List<MioBlockPos[]> migrations = new ArrayList<>();
        for (final Block block : blocks) {
            final MioBlockPos oldPos = LengPerBukkitAdapters.toBlockPos(block.getLocation());
            final LengPerMioHost.PlacedMioBlock placed = this.host.getPlacedBlock(oldPos);
            if (placed == null) {
                continue;
            }
            final Optional<MioBlockDefinition> defOpt = this.engine.getRegistries().blocks().get(placed.blockId());
            if (defOpt.isPresent() && defOpt.get().immovable()) {
                return false;
            }
            final MioBlockPos newPos = new MioBlockPos(
                oldPos.worldName(),
                oldPos.x() + dir.getModX(),
                oldPos.y() + dir.getModY(),
                oldPos.z() + dir.getModZ()
            );
            migrations.add(new MioBlockPos[]{oldPos, newPos});
        }
        // Apply moves in reverse order to avoid clobbering adjacent custom blocks in a pushed line
        for (int i = migrations.size() - 1; i >= 0; i--) {
            this.host.movePlacedBlock(migrations.get(i)[0], migrations.get(i)[1]);
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(final EntityExplodeEvent event) {
        handleExplosionBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(final BlockExplodeEvent event) {
        handleExplosionBlocks(event.blockList());
    }

    private void handleExplosionBlocks(final List<Block> affectedBlocks) {
        final Iterator<Block> it = affectedBlocks.iterator();
        while (it.hasNext()) {
            final Block block = it.next();
            final MioBlockPos pos = LengPerBukkitAdapters.toBlockPos(block.getLocation());
            final LengPerMioHost.PlacedMioBlock placed = this.host.getPlacedBlock(pos);
            if (placed == null) {
                continue;
            }
            final Optional<MioBlockDefinition> defOpt = this.engine.getRegistries().blocks().get(placed.blockId());
            if (defOpt.isEmpty()) {
                this.host.removePlacedBlock(pos);
                continue;
            }
            final MioBlockDefinition def = defOpt.get();
            // High blast resistance (>= 1200 like obsidian) or immovable machines resist explosions
            if (def.blastResistance() >= 1200.0f) {
                it.remove();
                continue;
            }
            this.host.removePlacedBlock(pos);
            def.behavior().onBreak(new MioBlockContext(
                placed.blockId(), pos, Optional.empty(), placed.blockEntityData(), block.getWorld().getFullTime()
            ));
            if (def.dropItemId().isPresent()) {
                it.remove();
                block.setType(org.bukkit.Material.AIR);
                this.host.createNativeItemStack(def.dropItemId().get(), 1)
                    .filter(ItemStack.class::isInstance)
                    .map(ItemStack.class::cast)
                    .ifPresent(drop -> block.getWorld().dropItemNaturally(block.getLocation(), drop));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(final BlockBurnEvent event) {
        if (this.host.getPlacedBlock(LengPerBukkitAdapters.toBlockPos(event.getBlock().getLocation())) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFade(final BlockFadeEvent event) {
        if (this.host.getPlacedBlock(LengPerBukkitAdapters.toBlockPos(event.getBlock().getLocation())) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(final EntityChangeBlockEvent event) {
        if (this.host.getPlacedBlock(LengPerBukkitAdapters.toBlockPos(event.getBlock().getLocation())) != null) {
            event.setCancelled(true);
        }
    }

    // ==================== 玩家物品、方块与实体交互 ====================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerInteract(final PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        final Player player = event.getPlayer();
        final MioPlayerRef playerRef = LengPerBukkitAdapters.wrapPlayer(player, this.host);

        // 1. Check custom block right-click interaction
        final Block clickedBlock = event.getClickedBlock();
        if (clickedBlock != null && event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            final MioBlockPos pos = LengPerBukkitAdapters.toBlockPos(clickedBlock.getLocation());
            final LengPerMioHost.PlacedMioBlock placed = this.host.getPlacedBlock(pos);
            if (placed != null) {
                final Optional<MioBlockDefinition> defOpt = this.engine.getRegistries().blocks().get(placed.blockId());
                if (defOpt.isPresent()) {
                    final MioBlockContext ctx = new MioBlockContext(
                        placed.blockId(),
                        pos,
                        Optional.of(playerRef),
                        placed.blockEntityData(),
                        player.getWorld().getFullTime()
                    );
                    final MioCustomBlockInteractEvent mioEvent = this.engine.getEventBus()
                        .post(new MioCustomBlockInteractEvent(defOpt.get(), ctx));
                    if (mioEvent.isCancelled()) {
                        event.setCancelled(true);
                        return;
                    }
                    if (defOpt.get().behavior().onInteract(ctx)) {
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }

        // 2. Check custom item right-click usage
        final ItemStack held = event.getItem();
        if (held != null && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            final Optional<MioKey> itemIdOpt = this.host.identifyNativeItemStack(held);
            if (itemIdOpt.isPresent()) {
                final Optional<MioItemDefinition> itemDefOpt = this.engine.getRegistries().items().get(itemIdOpt.get());
                if (itemDefOpt.isPresent()) {
                    final Optional<MioBlockPos> targetPos = clickedBlock == null
                        ? Optional.empty()
                        : Optional.of(LengPerBukkitAdapters.toBlockPos(clickedBlock.getLocation()));
                    final MioItemContext itemCtx = new MioItemContext(
                        itemIdOpt.get(),
                        playerRef,
                        held.getAmount(),
                        targetPos,
                        Optional.empty(),
                        Map.of()
                    );
                    final MioCustomItemUseEvent mioEvent = this.engine.getEventBus()
                        .post(new MioCustomItemUseEvent(itemDefOpt.get(), itemCtx));
                    if (mioEvent.isCancelled()) {
                        event.setCancelled(true);
                        return;
                    }
                    if (itemDefOpt.get().behavior().onUse(itemCtx)) {
                        event.setCancelled(true);
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBlockPlace(final BlockPlaceEvent event) {
        final ItemStack item = event.getItemInHand();
        if (!item.hasItemMeta()) {
            return;
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        final String rawBlockId = meta.getPersistentDataContainer().get(LengPerMioHost.PDC_MIO_BLOCK_ID, PersistentDataType.STRING);
        if (rawBlockId == null || rawBlockId.isBlank()) {
            return;
        }
        final MioKey blockId = MioKey.parse(rawBlockId);
        final Optional<MioBlockDefinition> defOpt = this.engine.getRegistries().blocks().get(blockId);
        if (defOpt.isEmpty()) {
            return;
        }
        final MioBlockPos pos = LengPerBukkitAdapters.toBlockPos(event.getBlockPlaced().getLocation());
        final Map<String, Object> blockEntityData = new ConcurrentHashMap<>();
        final MioBlockContext ctx = new MioBlockContext(
            blockId,
            pos,
            Optional.of(LengPerBukkitAdapters.wrapPlayer(event.getPlayer(), this.host)),
            blockEntityData,
            event.getBlockPlaced().getWorld().getFullTime()
        );
        final MioCustomBlockPlaceEvent mioEvent = this.engine.getEventBus()
            .post(new MioCustomBlockPlaceEvent(defOpt.get(), ctx));
        if (mioEvent.isCancelled()) {
            event.setCancelled(true);
            return;
        }
        this.host.putPlacedBlock(pos, blockId, blockEntityData);
        defOpt.get().behavior().onPlace(ctx);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBlockBreak(final BlockBreakEvent event) {
        final MioBlockPos pos = LengPerBukkitAdapters.toBlockPos(event.getBlock().getLocation());
        final LengPerMioHost.PlacedMioBlock placed = this.host.getPlacedBlock(pos);
        if (placed != null) {
            final Optional<MioBlockDefinition> defOpt = this.engine.getRegistries().blocks().get(placed.blockId());
            if (defOpt.isPresent()) {
                final MioBlockContext ctx = new MioBlockContext(
                    placed.blockId(),
                    pos,
                    Optional.of(LengPerBukkitAdapters.wrapPlayer(event.getPlayer(), this.host)),
                    placed.blockEntityData(),
                    event.getBlock().getWorld().getFullTime()
                );
                final MioCustomBlockBreakEvent mioEvent = this.engine.getEventBus()
                    .post(new MioCustomBlockBreakEvent(defOpt.get(), ctx));
                if (mioEvent.isCancelled()) {
                    event.setCancelled(true);
                    return;
                }
                this.host.removePlacedBlock(pos);
                defOpt.get().behavior().onBreak(ctx);
                defOpt.get().dropItemId().ifPresent(dropKey -> {
                    event.setDropItems(false);
                    this.host.createNativeItemStack(dropKey, 1)
                        .filter(ItemStack.class::isInstance)
                        .map(ItemStack.class::cast)
                        .ifPresent(drop -> event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), drop));
                });
            }
        }

        final ItemStack tool = event.getPlayer().getInventory().getItemInMainHand();
        this.host.identifyNativeItemStack(tool)
            .flatMap(this.engine.getRegistries().items()::get)
            .ifPresent(itemDef -> itemDef.behavior().onMineBlock(new MioItemContext(
                itemDef.id(),
                LengPerBukkitAdapters.wrapPlayer(event.getPlayer(), this.host),
                tool.getAmount(),
                Optional.of(pos),
                Optional.empty(),
                Map.of()
            )));
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player attacker) {
            final ItemStack weapon = attacker.getInventory().getItemInMainHand();
            this.host.identifyNativeItemStack(weapon)
                .flatMap(this.engine.getRegistries().items()::get)
                .ifPresent(itemDef -> itemDef.behavior().onHitEntity(new MioItemContext(
                    itemDef.id(),
                    LengPerBukkitAdapters.wrapPlayer(attacker, this.host),
                    weapon.getAmount(),
                    Optional.empty(),
                    Optional.of(LengPerBukkitAdapters.wrapEntity(event.getEntity())),
                    Map.of()
                ), event.getFinalDamage()));
        }

        this.host.getTrackedEntityType(event.getEntity().getUniqueId())
            .flatMap(this.engine.getRegistries().entities()::get)
            .ifPresent(def -> def.behavior().onDamage(LengPerBukkitAdapters.wrapEntity(event.getEntity()), event.getFinalDamage()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(final EntityDeathEvent event) {
        this.host.getTrackedEntityType(event.getEntity().getUniqueId())
            .flatMap(this.engine.getRegistries().entities()::get)
            .ifPresent(def -> {
                def.behavior().onDeath(LengPerBukkitAdapters.wrapEntity(event.getEntity()));
                this.host.untrackEntity(event.getEntity().getUniqueId());
            });
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInteractEntity(final PlayerInteractEntityEvent event) {
        this.host.getTrackedEntityType(event.getRightClicked().getUniqueId())
            .flatMap(this.engine.getRegistries().entities()::get)
            .ifPresent(def -> {
                final boolean handled = def.behavior().onInteract(
                    LengPerBukkitAdapters.wrapEntity(event.getRightClicked()),
                    LengPerBukkitAdapters.wrapPlayer(event.getPlayer(), this.host)
                );
                if (handled) {
                    event.setCancelled(true);
                }
            });
    }
}
