package org.lengper.mio.api.registry;

/**
 * 自研类模组物品行为接口。
 */
public interface MioItemBehavior {

    MioItemBehavior NONE = new MioItemBehavior() {};

    /** 玩家右键使用物品，返回 true 表示已消耗/拦截默认原版交互 */
    default boolean onUse(final MioItemContext context) {
        return false;
    }

    /** 玩家使用该物品攻击实体 */
    default void onHitEntity(final MioItemContext context, final double damage) {
    }

    /** 玩家使用该物品破坏方块 */
    default void onMineBlock(final MioItemContext context) {
    }

    /** 物品在玩家背包中周期性 Tick */
    default void onInventoryTick(final MioItemContext context, final long tickCount) {
    }
}
