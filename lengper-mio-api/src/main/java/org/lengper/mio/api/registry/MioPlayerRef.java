package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.UUID;

/**
 * 轻量级玩家句柄，可与 Bukkit {@code Player} 及 NMS {@code ServerPlayer} 无缝互通。
 */
public interface MioPlayerRef extends MioHandle {

    UUID uniqueId();

    String name();

    String worldName();

    boolean isOnline();

    boolean hasPermission(String permission);

    void sendMessage(String message);

    void sendActionBar(String message);

    boolean giveCustomItem(MioKey itemId, int amount);

    void sendCustomPayload(MioKey channelId, byte[] data);
}
