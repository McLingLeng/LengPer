package org.lengper.mio.runtime.network;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.event.builtin.MioNetworkPacketEvent;
import org.lengper.mio.api.network.MioNetworkChannel;
import org.lengper.mio.api.network.MioNetworkManager;
import org.lengper.mio.api.network.MioPacketContext;
import org.lengper.mio.api.network.MioPacketHandler;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.runtime.MioServerHost;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 澪式自定义网络通道管理器实现（同时桥接 Paper 插件通道与 Leaf 模组协议层）。
 */
public final class DefaultMioNetworkManager implements MioNetworkManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Mio-Network");

    private record ChannelEntry(DefaultChannel channel, MioPacketHandler handler) {
    }

    private final Map<MioKey, ChannelEntry> channels = new ConcurrentHashMap<>();
    private final MioEventBus eventBus;
    private final MioServerHost host;

    public DefaultMioNetworkManager(final MioEventBus eventBus, final MioServerHost host) {
        this.eventBus = Objects.requireNonNull(eventBus);
        this.host = Objects.requireNonNull(host);
    }

    @Override
    public MioNetworkChannel registerChannel(final String ownerPluginId, final MioKey channelId, final MioPacketHandler handler) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(channelId);
        Objects.requireNonNull(handler);
        final DefaultChannel channel = new DefaultChannel(channelId, ownerPluginId, this.host);
        final ChannelEntry existing = this.channels.putIfAbsent(channelId, new ChannelEntry(channel, handler));
        if (existing != null) {
            throw new IllegalArgumentException(
                "Channel '" + channelId + "' is already registered by '" + existing.channel().ownerPluginId() + "'"
            );
        }
        this.host.onChannelRegistered(ownerPluginId, channelId);
        return channel;
    }

    @Override
    public boolean unregisterChannel(final MioKey channelId) {
        final ChannelEntry removed = this.channels.remove(channelId);
        if (removed != null) {
            this.host.onChannelUnregistered(channelId);
            return true;
        }
        return false;
    }

    @Override
    public int unregisterAll(final String ownerPluginId) {
        int count = 0;
        for (final Map.Entry<MioKey, ChannelEntry> entry : this.channels.entrySet()) {
            if (ownerPluginId.equals(entry.getValue().channel().ownerPluginId())) {
                if (this.channels.remove(entry.getKey(), entry.getValue())) {
                    this.host.onChannelUnregistered(entry.getKey());
                    count++;
                }
            }
        }
        return count;
    }

    @Override
    public Optional<MioNetworkChannel> getChannel(final MioKey channelId) {
        final ChannelEntry entry = this.channels.get(channelId);
        return entry == null ? Optional.empty() : Optional.of(entry.channel());
    }

    @Override
    public Collection<MioNetworkChannel> getChannels() {
        return this.channels.values().stream()
            .<MioNetworkChannel>map(ChannelEntry::channel)
            .toList();
    }

    @Override
    public Set<MioKey> getRegisteredChannelIds() {
        return Set.copyOf(this.channels.keySet());
    }

    @Override
    public boolean dispatchInbound(final MioKey channelId, final MioPlayerRef player, final byte[] payload) {
        final ChannelEntry entry = this.channels.get(channelId);
        if (entry == null) {
            return false;
        }
        final MioNetworkPacketEvent event = this.eventBus.post(new MioNetworkPacketEvent(channelId, player, payload));
        if (event.isCancelled()) {
            return true;
        }
        try {
            entry.handler().handle(new MioPacketContext(channelId, player, payload));
        } catch (Throwable t) {
            LOGGER.error("Error handling inbound Mio packet on channel '{}' from player '{}'",
                channelId, player.name(), t);
        }
        return true;
    }

    private record DefaultChannel(MioKey id, String ownerPluginId, MioServerHost host) implements MioNetworkChannel {
        @Override
        public void send(final MioPlayerRef player, final byte[] payload) {
            this.host.sendCustomPayload(player, this.id, payload);
        }

        @Override
        public void broadcast(final byte[] payload) {
            this.host.broadcastCustomPayload(this.id, payload);
        }
    }
}
