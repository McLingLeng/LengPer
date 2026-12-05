package org.lengper.mio.api.persistence;

import org.lengper.mio.api.MioKey;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 玩家/实体/世界级持久化数据附件键（对标 NeoForge {@code AttachmentType}）。
 *
 * @param id            唯一标识（如 {@code arcanetech:mana_pool}）
 * @param type          数据类型
 * @param defaultValue  默认值工厂
 * @param copyOnRespawn 玩家死亡重生时是否保留
 */
public record MioAttachmentKey<T>(
    MioKey id,
    Class<T> type,
    Supplier<T> defaultValue,
    boolean copyOnRespawn
) {
    public MioAttachmentKey {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(defaultValue, "defaultValue");
    }

    public static <T> MioAttachmentKey<T> of(final MioKey id, final Class<T> type, final Supplier<T> defaultValue) {
        return new MioAttachmentKey<>(id, type, defaultValue, true);
    }
}
