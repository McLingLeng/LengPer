package org.lengper.mio.runtime.persistence;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.persistence.MioAttachmentKey;
import org.lengper.mio.api.persistence.MioDataAttachmentService;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 线程安全的玩家/实体/世界级持久化数据附件运行时实现。
 */
public final class DefaultMioDataAttachmentService implements MioDataAttachmentService {

    private final Map<UUID, Map<MioKey, Object>> entityData = new ConcurrentHashMap<>();
    private final Map<String, Map<MioKey, Object>> worldData = new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getOrCreateEntityData(final UUID entityId, final MioAttachmentKey<T> key) {
        final Map<MioKey, Object> map = this.entityData.computeIfAbsent(entityId, ignored -> new ConcurrentHashMap<>());
        return (T) map.computeIfAbsent(key.id(), ignored -> key.defaultValue().get());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Optional<T> getEntityData(final UUID entityId, final MioAttachmentKey<T> key) {
        final Map<MioKey, Object> map = this.entityData.get(entityId);
        if (map == null) {
            return Optional.empty();
        }
        final Object value = map.get(key.id());
        return value != null && key.type().isInstance(value) ? Optional.of((T) value) : Optional.empty();
    }

    @Override
    public <T> void setEntityData(final UUID entityId, final MioAttachmentKey<T> key, final T value) {
        this.entityData.computeIfAbsent(entityId, ignored -> new ConcurrentHashMap<>()).put(key.id(), value);
    }

    @Override
    public void removeEntityData(final UUID entityId, final MioAttachmentKey<?> key) {
        final Map<MioKey, Object> map = this.entityData.get(entityId);
        if (map != null) {
            map.remove(key.id());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getOrCreateWorldData(final String worldName, final MioAttachmentKey<T> key) {
        final Map<MioKey, Object> map = this.worldData.computeIfAbsent(worldName, ignored -> new ConcurrentHashMap<>());
        return (T) map.computeIfAbsent(key.id(), ignored -> key.defaultValue().get());
    }

    @Override
    public <T> void setWorldData(final String worldName, final MioAttachmentKey<T> key, final T value) {
        this.worldData.computeIfAbsent(worldName, ignored -> new ConcurrentHashMap<>()).put(key.id(), value);
    }
}
