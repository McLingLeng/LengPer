package org.lengper.mio.api.network;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.nio.charset.StandardCharsets;

/**
 * 自定义网络通道数据包接收上下文。
 */
public record MioPacketContext(
    MioKey channelId,
    MioPlayerRef player,
    byte[] payload
) {
    public MioPacketContext {
        payload = payload == null ? new byte[0] : payload.clone();
    }

    public String payloadAsUtf8() {
        return new String(this.payload, StandardCharsets.UTF_8);
    }

    public void reply(final byte[] response) {
        this.player.sendCustomPayload(this.channelId, response);
    }

    public void replyUtf8(final String text) {
        reply(text.getBytes(StandardCharsets.UTF_8));
    }
}
