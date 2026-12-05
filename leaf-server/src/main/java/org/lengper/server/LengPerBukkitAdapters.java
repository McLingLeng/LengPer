package org.lengper.server;

import net.kyori.adventure.text.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Damageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.leavesmc.leaves.protocol.core.ProtocolUtils;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioBlockPos;
import org.lengper.mio.api.registry.MioEntityRef;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.util.Optional;
import java.util.UUID;

/**
 * Bukkit / Paper / NMS 原生对象与澪式 API 句柄之间的零摩擦适配器。
 */
public final class LengPerBukkitAdapters {

    private LengPerBukkitAdapters() {
    }

    public static MioPlayerRef wrapPlayer(final Player player, final LengPerMioHost host) {
        return new BukkitPlayerRef(player, host);
    }

    public static MioPlayerRef wrapServerPlayer(final ServerPlayer serverPlayer, final LengPerMioHost host) {
        return new BukkitPlayerRef(serverPlayer.getBukkitEntity(), host);
    }

    public static MioEntityRef wrapEntity(final Entity entity) {
        return new BukkitEntityRef(entity);
    }

    public static MioBlockPos toBlockPos(final Location location) {
        return new MioBlockPos(
            location.getWorld() != null ? location.getWorld().getName() : "world",
            location.getBlockX(),
            location.getBlockY(),
            location.getBlockZ()
        );
    }

    private static final class BukkitPlayerRef implements MioPlayerRef {

        private final Player player;
        private final LengPerMioHost host;

        private BukkitPlayerRef(final Player player, final LengPerMioHost host) {
            this.player = player;
            this.host = host;
        }

        @Override public UUID uniqueId() { return this.player.getUniqueId(); }
        @Override public String name() { return this.player.getName(); }
        @Override public String worldName() { return this.player.getWorld().getName(); }
        @Override public boolean isOnline() { return this.player.isOnline(); }
        @Override public boolean hasPermission(final String permission) { return this.player.hasPermission(permission); }
        @Override public void sendMessage(final String message) { this.player.sendMessage(Component.text(message)); }
        @Override public void sendActionBar(final String message) { this.player.sendActionBar(Component.text(message)); }

        @Override
        public boolean giveCustomItem(final MioKey itemId, final int amount) {
            final Optional<Object> created = this.host.createNativeItemStack(itemId, amount);
            if (created.isEmpty() || !(created.get() instanceof ItemStack stack)) {
                return false;
            }
            this.player.getInventory().addItem(stack).values()
                .forEach(overflow -> this.player.getWorld().dropItemNaturally(this.player.getLocation(), overflow));
            return true;
        }

        @Override
        public void sendCustomPayload(final MioKey channelId, final byte[] data) {
            if (this.player instanceof CraftPlayer craftPlayer) {
                final Identifier id = Identifier.fromNamespaceAndPath(channelId.namespace(), channelId.path());
                final byte[] bytes = data == null ? new byte[0] : data;
                ProtocolUtils.sendBytebufPacket(craftPlayer.getHandle(), id, buf -> buf.writeBytes(bytes));
            }
        }

        @Override
        public <T> Optional<T> unwrap(final Class<T> nativeType) {
            if (nativeType.isInstance(this.player)) {
                return Optional.of(nativeType.cast(this.player));
            }
            if (this.player instanceof CraftPlayer craftPlayer) {
                final ServerPlayer handle = craftPlayer.getHandle();
                if (nativeType.isInstance(handle)) {
                    return Optional.of(nativeType.cast(handle));
                }
            }
            return Optional.empty();
        }
    }

    private static final class BukkitEntityRef implements MioEntityRef {

        private final Entity entity;

        private BukkitEntityRef(final Entity entity) {
            this.entity = entity;
        }

        @Override public UUID uniqueId() { return this.entity.getUniqueId(); }
        @Override public String entityType() { return this.entity.getType().name(); }
        @Override public MioBlockPos position() { return toBlockPos(this.entity.getLocation()); }

        @Override
        public double health() {
            return this.entity instanceof Damageable dmg ? dmg.getHealth() : 0.0;
        }

        @Override
        public void setHealth(final double health) {
            if (this.entity instanceof Damageable dmg) {
                dmg.setHealth(Math.max(0.0, health));
            }
        }

        @Override public boolean isAlive() { return this.entity.isValid() && !this.entity.isDead(); }
        @Override public void remove() { this.entity.remove(); }

        @Override
        public <T> Optional<T> unwrap(final Class<T> nativeType) {
            if (nativeType.isInstance(this.entity)) {
                return Optional.of(nativeType.cast(this.entity));
            }
            if (this.entity instanceof CraftEntity craftEntity) {
                final net.minecraft.world.entity.Entity handle = craftEntity.getHandle();
                if (nativeType.isInstance(handle)) {
                    return Optional.of(nativeType.cast(handle));
                }
            }
            return Optional.empty();
        }
    }
}
