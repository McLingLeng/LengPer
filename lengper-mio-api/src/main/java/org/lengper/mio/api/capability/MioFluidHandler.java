package org.lengper.mio.api.capability;

/**
 * 标准流体储罐交互接口。
 */
public interface MioFluidHandler {

    int getTanks();

    MioFluidStack getFluidInTank(int tank);

    long getTankCapacity(int tank);

    long fill(MioFluidStack resource, boolean simulate);

    MioFluidStack drain(long maxDrainMb, boolean simulate);
}
