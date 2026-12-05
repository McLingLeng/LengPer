package org.lengper.mio.api.capability;

/**
 * 标准能量存储接口（FE/ME 风格，所有科技/魔法类澪式插件共享同一套能量互通协议）。
 */
public interface MioEnergyStorage {

    /** 尝试充入能量，返回实际充入量；{@code simulate=true} 时仅试算不修改状态 */
    long receiveEnergy(long maxReceive, boolean simulate);

    /** 尝试提取能量，返回实际提取量；{@code simulate=true} 时仅试算不修改状态 */
    long extractEnergy(long maxExtract, boolean simulate);

    long getEnergyStored();

    long getMaxEnergyStored();

    boolean canExtract();

    boolean canReceive();
}
