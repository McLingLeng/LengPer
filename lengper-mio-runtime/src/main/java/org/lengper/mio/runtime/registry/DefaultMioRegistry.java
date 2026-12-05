package org.lengper.mio.runtime.registry;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioRegistry;
import org.lengper.mio.api.registry.MioTagKey;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 线程安全的澪式类模组注册表实现。
 */
public final class DefaultMioRegistry<T> implements MioRegistry<T> {

    private final MioKey key;
    private final Class<T> valueType;
    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<MioKey, T> values = new LinkedHashMap<>();
    private final Map<MioKey, String> owners = new LinkedHashMap<>();
    private final Map<MioTagKey<T>, Set<MioKey>> tagToMembers = new LinkedHashMap<>();
    private final Map<MioKey, Set<MioTagKey<T>>> memberToTags = new LinkedHashMap<>();
    private final BiConsumer<String, T> onRegister;
    private final Consumer<MioKey> onUnregister;
    private volatile boolean frozen;

    public DefaultMioRegistry(
        final MioKey key,
        final Class<T> valueType,
        final BiConsumer<String, T> onRegister,
        final Consumer<MioKey> onUnregister
    ) {
        this.key = Objects.requireNonNull(key);
        this.valueType = Objects.requireNonNull(valueType);
        this.onRegister = onRegister;
        this.onUnregister = onUnregister;
    }

    public void freeze() {
        this.frozen = true;
    }

    public void unfreeze() {
        this.frozen = false;
    }

    @Override
    public MioKey key() {
        return this.key;
    }

    @Override
    public Class<T> valueType() {
        return this.valueType;
    }

    @Override
    public boolean isFrozen() {
        return this.frozen;
    }

    @Override
    public T register(final String ownerPluginId, final MioKey id, final T value) {
        Objects.requireNonNull(ownerPluginId, "ownerPluginId cannot be null");
        Objects.requireNonNull(id, "id cannot be null");
        Objects.requireNonNull(value, "value cannot be null");
        if (!this.valueType.isInstance(value)) {
            throw new IllegalArgumentException("Expected " + this.valueType.getName() + " but got " + value.getClass().getName());
        }
        this.lock.writeLock().lock();
        try {
            if (this.frozen) {
                throw new IllegalStateException("Registry '" + this.key + "' is frozen; register during onRegisterContent or unfreeze during reload");
            }
            if (this.values.containsKey(id)) {
                throw new IllegalArgumentException(
                    "Duplicate registry key '" + id + "' in registry '" + this.key
                        + "' (already owned by '" + this.owners.get(id) + "')"
                );
            }
            this.values.put(id, value);
            this.owners.put(id, ownerPluginId);
        } finally {
            this.lock.writeLock().unlock();
        }
        if (this.onRegister != null) {
            this.onRegister.accept(ownerPluginId, value);
        }
        return value;
    }

    @Override
    public Optional<T> get(final MioKey id) {
        this.lock.readLock().lock();
        try {
            return Optional.ofNullable(this.values.get(id));
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public Optional<String> getOwner(final MioKey id) {
        this.lock.readLock().lock();
        try {
            return Optional.ofNullable(this.owners.get(id));
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public boolean contains(final MioKey id) {
        this.lock.readLock().lock();
        try {
            return this.values.containsKey(id);
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public Set<MioKey> keys() {
        this.lock.readLock().lock();
        try {
            return Set.copyOf(this.values.keySet());
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public Collection<T> values() {
        this.lock.readLock().lock();
        try {
            return List.copyOf(this.values.values());
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public Map<MioKey, T> entries() {
        this.lock.readLock().lock();
        try {
            return Collections.unmodifiableMap(new LinkedHashMap<>(this.values));
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public int size() {
        this.lock.readLock().lock();
        try {
            return this.values.size();
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public void tag(final MioTagKey<T> tag, final MioKey entryId) {
        Objects.requireNonNull(tag, "tag cannot be null");
        Objects.requireNonNull(entryId, "entryId cannot be null");
        this.lock.writeLock().lock();
        try {
            if (!this.values.containsKey(entryId)) {
                throw new IllegalArgumentException("Cannot tag unregistered entry '" + entryId + "' in registry '" + this.key + "'");
            }
            this.tagToMembers.computeIfAbsent(tag, ignored -> new LinkedHashSet<>()).add(entryId);
            this.memberToTags.computeIfAbsent(entryId, ignored -> new LinkedHashSet<>()).add(tag);
        } finally {
            this.lock.writeLock().unlock();
        }
    }

    @Override
    public Set<MioKey> getTagMembers(final MioTagKey<T> tag) {
        this.lock.readLock().lock();
        try {
            final Set<MioKey> set = this.tagToMembers.get(tag);
            return set == null ? Set.of() : Set.copyOf(set);
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public Set<MioTagKey<T>> getTagsFor(final MioKey entryId) {
        this.lock.readLock().lock();
        try {
            final Set<MioTagKey<T>> set = this.memberToTags.get(entryId);
            return set == null ? Set.of() : Set.copyOf(set);
        } finally {
            this.lock.readLock().unlock();
        }
    }

    @Override
    public int unregisterByOwner(final String ownerPluginId) {
        final List<MioKey> removed = new ArrayList<>();
        this.lock.writeLock().lock();
        try {
            for (final Map.Entry<MioKey, String> entry : this.owners.entrySet()) {
                if (ownerPluginId.equals(entry.getValue())) {
                    removed.add(entry.getKey());
                }
            }
            for (final MioKey k : removed) {
                this.values.remove(k);
                this.owners.remove(k);
                final Set<MioTagKey<T>> tags = this.memberToTags.remove(k);
                if (tags != null) {
                    for (final MioTagKey<T> tag : tags) {
                        final Set<MioKey> members = this.tagToMembers.get(tag);
                        if (members != null) {
                            members.remove(k);
                            if (members.isEmpty()) {
                                this.tagToMembers.remove(tag);
                            }
                        }
                    }
                }
            }
        } finally {
            this.lock.writeLock().unlock();
        }
        if (this.onUnregister != null) {
            for (final MioKey k : removed) {
                this.onUnregister.accept(k);
            }
        }
        return removed.size();
    }
}
