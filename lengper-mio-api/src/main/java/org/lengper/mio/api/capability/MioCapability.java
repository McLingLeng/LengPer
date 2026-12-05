package org.lengper.mio.api.capability;

import org.lengper.mio.api.MioKey;

import java.util.Objects;

/**
 * 强类型跨插件能力令牌（对标 NeoForge Capability / Fabric Transfer API），
 * 用于不同澪式插件与 Bukkit 插件之间的能量、流体、物品管道互联互通。
 */
public final class MioCapability<T> {

    public static final MioCapability<MioEnergyStorage> ENERGY = of(MioKey.lengper("energy"), MioEnergyStorage.class);
    public static final MioCapability<MioFluidHandler> FLUID = of(MioKey.lengper("fluid"), MioFluidHandler.class);
    public static final MioCapability<MioItemHandler> ITEMS = of(MioKey.lengper("items"), MioItemHandler.class);

    private final MioKey id;
    private final Class<T> type;

    private MioCapability(final MioKey id, final Class<T> type) {
        this.id = Objects.requireNonNull(id, "capability id cannot be null");
        this.type = Objects.requireNonNull(type, "capability type cannot be null");
    }

    public static <T> MioCapability<T> of(final MioKey id, final Class<T> type) {
        return new MioCapability<>(id, type);
    }

    public MioKey id() { return this.id; }
    public Class<T> type() { return this.type; }

    @Override
    public boolean equals(final Object o) {
        return o instanceof MioCapability<?> other && this.id.equals(other.id) && this.type.equals(other.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.id, this.type);
    }

    @Override
    public String toString() {
        return "MioCapability[" + this.id + " -> " + this.type.getSimpleName() + "]";
    }
}
