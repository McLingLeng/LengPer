package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 澪式插件类模组内容注册表，支持命名空间注册、冻结/解冻、所属插件追踪、标签索引与卸载自动清理。
 */
public interface MioRegistry<T> {

    MioKey key();

    Class<T> valueType();

    boolean isFrozen();

    T register(String ownerPluginId, MioKey id, T value);

    Optional<T> get(MioKey id);

    Optional<String> getOwner(MioKey id);

    boolean contains(MioKey id);

    Set<MioKey> keys();

    Collection<T> values();

    Map<MioKey, T> entries();

    int size();

    void tag(MioTagKey<T> tag, MioKey entryId);

    Set<MioKey> getTagMembers(MioTagKey<T> tag);

    Set<MioTagKey<T>> getTagsFor(MioKey entryId);

    /**
     * 卸载指定插件所注册的全部条目（热重载与插件禁用时自动调用）。
     */
    int unregisterByOwner(String ownerPluginId);
}
