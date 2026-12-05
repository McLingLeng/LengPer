package org.lengper.mio.api.network;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.nio.charset.StandardCharsets;

/**
 * 已注册的澪式双向网络通道句柄（同时对接 Paper CustomPayload 与 Leaf LeavesProtocolManager）。
 */
public interface MioNetworkChannel {

    MioKey id();

    String ownerPluginId();

    void send(MioPlayerRef player, byte[] payload);

    default void sendUtf8(final MioPlayerRef player, final String text) {
        send(player, text.getBytes(StandardCharsets.UTF_8));
    }

    void broadcast(byte[] payload);

    default void broadcastUtf8(final String text) {
        broadcast(text.getBytes(StandardCharsets.UTF_8));
    }
}
