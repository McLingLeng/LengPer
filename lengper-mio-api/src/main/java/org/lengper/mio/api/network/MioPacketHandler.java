package org.lengper.mio.api.network;

/**
 * 澪式自定义网络通道处理器。
 */
@FunctionalInterface
public interface MioPacketHandler {

    void handle(MioPacketContext context);
}
