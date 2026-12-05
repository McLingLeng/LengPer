package org.lengper.mio.api.capability;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 开箱即用的线程安全能量缓存实现（同时支持直接绑定至 BlockEntity 持久化 {@code Map<String, Object>}）。
 */
public class SimpleMioEnergyStorage implements MioEnergyStorage {

    private final long capacity;
    private final long maxReceive;
    private final long maxExtract;
    private final AtomicLong stored;
    private final Map<String, Object> backingMap;
    private final String backingKey;

    public SimpleMioEnergyStorage(final long capacity, final long maxReceive, final long maxExtract, final long initial) {
        this(capacity, maxReceive, maxExtract, initial, null, null);
    }

    public SimpleMioEnergyStorage(final long capacity, final long maxTransfer) {
        this(capacity, maxTransfer, maxTransfer, 0L, null, null);
    }

    private SimpleMioEnergyStorage(
        final long capacity,
        final long maxReceive,
        final long maxExtract,
        final long initial,
        final Map<String, Object> backingMap,
        final String backingKey
    ) {
        if (capacity < 0) throw new IllegalArgumentException("capacity must be >= 0");
        this.capacity = capacity;
        this.maxReceive = Math.max(0, maxReceive);
        this.maxExtract = Math.max(0, maxExtract);
        this.stored = new AtomicLong(Math.max(0, Math.min(capacity, initial)));
        this.backingMap = backingMap;
        this.backingKey = backingKey;
        syncToBacking();
    }

    /**
     * 创建一个直接回写至 {@code blockEntityData}（从而自动随 Chunk PDC 持久化）的能量缓存视图。
     */
    public static SimpleMioEnergyStorage backedBy(
        final Map<String, Object> blockEntityData,
        final String key,
        final long capacity,
        final long maxReceive,
        final long maxExtract
    ) {
        Objects.requireNonNull(blockEntityData, "blockEntityData cannot be null");
        Objects.requireNonNull(key, "key cannot be null");
        long initial = 0L;
        final Object raw = blockEntityData.get(key);
        if (raw instanceof Number num) {
            initial = num.longValue();
        }
        return new SimpleMioEnergyStorage(capacity, maxReceive, maxExtract, initial, blockEntityData, key);
    }

    @Override
    public long receiveEnergy(final long maxReceive, final boolean simulate) {
        if (!canReceive() || maxReceive <= 0) return 0L;
        while (true) {
            final long current = this.stored.get();
            final long accepted = Math.min(this.capacity - current, Math.min(this.maxReceive, maxReceive));
            if (accepted <= 0 || simulate) return Math.max(0L, accepted);
            if (this.stored.compareAndSet(current, current + accepted)) {
                syncToBacking();
                return accepted;
            }
        }
    }

    @Override
    public long extractEnergy(final long maxExtract, final boolean simulate) {
        if (!canExtract() || maxExtract <= 0) return 0L;
        while (true) {
            final long current = this.stored.get();
            final long extracted = Math.min(current, Math.min(this.maxExtract, maxExtract));
            if (extracted <= 0 || simulate) return Math.max(0L, extracted);
            if (this.stored.compareAndSet(current, current - extracted)) {
                syncToBacking();
                return extracted;
            }
        }
    }

    @Override
    public long getEnergyStored() {
        return this.stored.get();
    }

    public void setEnergyStored(final long energy) {
        this.stored.set(Math.max(0, Math.min(this.capacity, energy)));
        syncToBacking();
    }

    @Override
    public long getMaxEnergyStored() {
        return this.capacity;
    }

    @Override
    public boolean canExtract() {
        return this.maxExtract > 0;
    }

    @Override
    public boolean canReceive() {
        return this.maxReceive > 0;
    }

    private void syncToBacking() {
        if (this.backingMap != null && this.backingKey != null) {
            this.backingMap.put(this.backingKey, this.stored.get());
        }
    }
}
