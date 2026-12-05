package org.lengper.mio.api.event.builtin;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.event.CancellableMioEvent;
import org.lengper.mio.api.registry.MioPlayerRef;

/**
 * 收到客户端自定义网络通道数据包事件（支持客户端模组与原版自定义载荷通道）。
 */
public final class MioNetworkPacketEvent extends CancellableMioEvent {

    private final MioKey channelId;
    private final MioPlayerRef player;
    private final byte[] payload;

    public MioNetworkPacketEvent(final MioKey channelId, final MioPlayerRef player, final byte[] payload) {
        this.channelId = channelId;
        this.player = player;
        this.payload = payload == null ? new byte[0] : payload.clone();
    }

    public MioKey channelId() {
        return this.channelId;
    }

    public MioPlayerRef player() {
        return this.player;
    }

    public byte[] payload() {
        return this.payload.clone();
    }
}
