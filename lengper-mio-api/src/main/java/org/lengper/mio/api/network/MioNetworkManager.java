package org.lengper.mio.api.network;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/**
 * 澪式网络协议通道管理器：让服务端澪式插件可以与客户端模组、原版自定义协议通道及 Bukkit 插件消息通道共存通信。
 */
public interface MioNetworkManager {

    MioNetworkChannel registerChannel(String ownerPluginId, MioKey channelId, MioPacketHandler handler);

    boolean unregisterChannel(MioKey channelId);

    int unregisterAll(String ownerPluginId);

    Optional<MioNetworkChannel> getChannel(MioKey channelId);

    Collection<MioNetworkChannel> getChannels();

    Set<MioKey> getRegisteredChannelIds();

    /**
     * 路由来自客户端的入站自定义载荷（由 Leaf / Paper 网络层调用）。
     *
     * @return 若已被任一澪式通道消费则返回 {@code true}
     */
    boolean dispatchInbound(MioKey channelId, MioPlayerRef player, byte[] payload);
}
