package org.lengper.mio.api.persistence;

import java.util.Optional;
import java.util.UUID;

/**
 * 玩家、实体与世界级持久化数据附件服务（支撑跨服/重启属性、全局电网与 ME 网络拓扑存档）。
 */
public interface MioDataAttachmentService {

    <T> T getOrCreateEntityData(UUID entityId, MioAttachmentKey<T> key);

    <T> Optional<T> getEntityData(UUID entityId, MioAttachmentKey<T> key);

    <T> void setEntityData(UUID entityId, MioAttachmentKey<T> key, T value);

    void removeEntityData(UUID entityId, MioAttachmentKey<?> key);

    <T> T getOrCreateWorldData(String worldName, MioAttachmentKey<T> key);

    <T> void setWorldData(String worldName, MioAttachmentKey<T> key, T value);
}
