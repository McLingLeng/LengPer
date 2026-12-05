package org.lengper.server;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.gui.MioGuiClickContext;
import org.lengper.mio.api.gui.MioGuiDefinition;
import org.lengper.mio.api.gui.MioGuiManager;
import org.lengper.mio.api.gui.MioGuiSession;
import org.lengper.mio.api.gui.MioGuiSlot;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LengPer 机器/插件容器界面管理器实现（基于 Paper 26.2 原生 Inventory + Adventure Component）。
 */
public final class LengPerGuiManager implements MioGuiManager, Listener {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-GUI");

    private final LengPerMioHost host;
    private final Map<UUID, ActiveSession> sessions = new ConcurrentHashMap<>();

    public LengPerGuiManager(final LengPerMioHost host) {
        this.host = host;
    }

    @Override
    public Optional<MioGuiSession> openGui(
        final MioPlayerRef playerRef,
        final MioGuiDefinition definition,
        final Map<String, Object> initialState
    ) {
        final Optional<Player> bukkitPlayerOpt = playerRef.unwrap(Player.class);
        if (bukkitPlayerOpt.isEmpty()) {
            return Optional.empty();
        }
        final Player player = bukkitPlayerOpt.get();
        final MioGuiHolder holder = new MioGuiHolder();
        final Inventory inv = Bukkit.createInventory(holder, definition.size(), Component.text(definition.title()));
        holder.inventory = inv;

        final Map<String, Object> state = new ConcurrentHashMap<>();
        if (initialState != null) {
            state.putAll(initialState);
        }

        final ActiveSession session = new ActiveSession(this.host, playerRef, player, definition, inv, state);
        holder.session = session;

        // Populate initial slots
        for (final Map.Entry<Integer, MioGuiSlot> entry : definition.initialSlots().entrySet()) {
            session.setSlot(entry.getKey(), entry.getValue());
        }
        this.sessions.put(player.getUniqueId(), session);
        definition.onOpen().accept(session);
        session.refresh();
        player.openInventory(inv);
        return Optional.of(session);
    }

    @Override
    public Optional<MioGuiSession> getActiveSession(final UUID playerId) {
        return Optional.ofNullable(this.sessions.get(playerId));
    }

    @Override
    public int activeSessionCount() {
        return this.sessions.size();
    }

    public void tickSessions(final long tickCount) {
        for (final ActiveSession session : this.sessions.values()) {
            final int interval = session.definition.refreshIntervalTicks();
            if (interval > 0 && tickCount % interval == 0 && session.isOpen()) {
                try {
                    session.definition.onTick().accept(session);
                } catch (Throwable t) {
                    LOGGER.error("Error ticking Mio GUI '{}'", session.definitionId(), t);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MioGuiHolder holder) || holder.session == null) {
            return;
        }
        final ActiveSession session = holder.session;
        final int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= session.inventory.getSize()) {
            // Clicked in player's bottom inventory; prevent shift-click moving into locked slots
            if (event.isShiftClick()) {
                event.setCancelled(true);
            }
            return;
        }

        final MioGuiSlot slotDef = session.slots.get(rawSlot);
        if (slotDef == null) {
            event.setCancelled(true);
            return;
        }
        if (!slotDef.allowTake() && !slotDef.allowPlace()) {
            event.setCancelled(true);
        }
        try {
            slotDef.onClick().accept(new MioGuiClickContext(
                session,
                session.viewer,
                rawSlot,
                event.isRightClick(),
                event.isShiftClick()
            ));
        } catch (Throwable t) {
            LOGGER.error("Error handling Mio GUI click on '{}' slot {}", session.definitionId(), rawSlot, t);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryDrag(final InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MioGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(final InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof MioGuiHolder holder) || holder.session == null) {
            return;
        }
        final ActiveSession session = holder.session;
        session.open = false;
        this.sessions.remove(event.getPlayer().getUniqueId(), session);
        try {
            session.definition.onClose().accept(session);
        } catch (Throwable t) {
            LOGGER.error("Error closing Mio GUI '{}'", session.definitionId(), t);
        }
    }

    private static final class MioGuiHolder implements InventoryHolder {
        private Inventory inventory;
        private ActiveSession session;

        @Override
        public Inventory getInventory() {
            return this.inventory;
        }
    }

    private static final class ActiveSession implements MioGuiSession {
        private final LengPerMioHost host;
        private final MioPlayerRef viewer;
        private final Player bukkitPlayer;
        private final MioGuiDefinition definition;
        private final Inventory inventory;
        private final Map<String, Object> state;
        private final Map<Integer, MioGuiSlot> slots = new ConcurrentHashMap<>();
        private volatile boolean open = true;

        ActiveSession(
            final LengPerMioHost host,
            final MioPlayerRef viewer,
            final Player bukkitPlayer,
            final MioGuiDefinition definition,
            final Inventory inventory,
            final Map<String, Object> state
        ) {
            this.host = host;
            this.viewer = viewer;
            this.bukkitPlayer = bukkitPlayer;
            this.definition = definition;
            this.inventory = inventory;
            this.state = state;
        }

        @Override public MioKey definitionId() { return this.definition.id(); }
        @Override public MioPlayerRef viewer() { return this.viewer; }
        @Override public Map<String, Object> state() { return this.state; }

        @Override
        public void setSlot(final int slot, final MioGuiSlot guiSlot) {
            if (slot < 0 || slot >= this.inventory.getSize()) {
                return;
            }
            this.slots.put(slot, guiSlot);
            this.inventory.setItem(slot, renderSlot(guiSlot));
        }

        @Override
        public void clearSlot(final int slot) {
            if (slot < 0 || slot >= this.inventory.getSize()) {
                return;
            }
            this.slots.remove(slot);
            this.inventory.setItem(slot, null);
        }

        @Override
        public void refresh() {
            for (final Map.Entry<Integer, MioGuiSlot> e : this.slots.entrySet()) {
                this.inventory.setItem(e.getKey(), renderSlot(e.getValue()));
            }
        }

        @Override
        public void close() {
            this.open = false;
            this.bukkitPlayer.closeInventory();
        }

        @Override
        public boolean isOpen() {
            return this.open && this.bukkitPlayer.isOnline();
        }

        private ItemStack renderSlot(final MioGuiSlot slot) {
            if (slot.customItemId().isPresent()) {
                final Optional<Object> nativeStack = this.host.createNativeItemStack(slot.customItemId().get(), slot.amount());
                if (nativeStack.isPresent() && nativeStack.get() instanceof ItemStack stack) {
                    return stack;
                }
            }
            Material mat = Material.matchMaterial(slot.material());
            if (mat == null) {
                mat = Material.GRAY_STAINED_GLASS_PANE;
            }
            final ItemStack stack = new ItemStack(mat, slot.amount());
            final ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                if (!slot.displayName().isEmpty()) {
                    meta.customName(Component.text(slot.displayName()));
                }
                if (!slot.lore().isEmpty()) {
                    final List<Component> lines = new ArrayList<>(slot.lore().size());
                    for (final String l : slot.lore()) {
                        lines.add(Component.text(l));
                    }
                    meta.lore(lines);
                }
                if (slot.customModelData() > 0) {
                    meta.setCustomModelData(slot.customModelData());
                }
                stack.setItemMeta(meta);
            }
            return stack;
        }
    }
}
