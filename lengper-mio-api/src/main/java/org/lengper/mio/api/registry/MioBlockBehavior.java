package org.lengper.mio.api.registry;

/**
 * 自研类模组方块行为与 BlockEntity Tick 接口。
 */
public interface MioBlockBehavior {

    MioBlockBehavior NONE = new MioBlockBehavior() {};

    default void onPlace(final MioBlockContext context) {
    }

    default void onBreak(final MioBlockContext context) {
    }

    /** 玩家右键交互方块，返回 true 表示拦截原版方块界面 */
    default boolean onInteract(final MioBlockContext context) {
        return false;
    }

    /** 类模组 BlockEntity 定时 Tick 回调（按 {@link MioBlockDefinition#tickInterval()} 调度） */
    default void onTick(final MioBlockContext context) {
    }

    default void onRedstoneChange(final MioBlockContext context, final int oldPower, final int newPower) {
    }
}
