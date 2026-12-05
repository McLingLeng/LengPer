package org.lengper.mio.api.capability;

import org.lengper.mio.api.MioKey;

import java.util.Objects;

/**
 * 不可变流体堆（以毫桶 mB 为单位，1000 mB = 1 桶）。
 */
public record MioFluidStack(MioKey fluidId, long amountMb) {

    public static final MioFluidStack EMPTY = new MioFluidStack(MioKey.minecraft("empty"), 0L);

    public MioFluidStack {
        Objects.requireNonNull(fluidId, "fluidId cannot be null");
        amountMb = Math.max(0L, amountMb);
    }

    public boolean isEmpty() {
        return this.amountMb <= 0L || this.fluidId.equals(EMPTY.fluidId);
    }
}
