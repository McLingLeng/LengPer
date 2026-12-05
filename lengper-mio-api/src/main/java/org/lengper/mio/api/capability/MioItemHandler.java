package org.lengper.mio.api.capability;

import org.lengper.mio.api.MioKey;

import java.util.Optional;

/**
 * 标准物品槽位自动化交互接口（用于机器、漏斗、管道系统）。
 */
public interface MioItemHandler {

    record SlotStack(MioKey itemId, int amount) {
    }

    int getSlots();

    Optional<SlotStack> getStackInSlot(int slot);

    int insertItem(int slot, MioKey itemId, int amount, boolean simulate);

    int extractItem(int slot, int maxAmount, boolean simulate);
}
