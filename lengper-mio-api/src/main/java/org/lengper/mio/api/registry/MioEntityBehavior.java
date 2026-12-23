package org.lengper.mio.api.registry;

/**
 * 自研类模组实体行为接口。
 */
public interface MioEntityBehavior {

    MioEntityBehavior NONE = new MioEntityBehavior() {};

    default void onSpawn(final MioEntityRef entity) {
    }

    /**
     * 线程契约（单核）：实体为 Bukkit 实体包装，本回调始终在主线程执行；
     * 多核区域并行仅适用于方块行为（见 {@link MioBlockBehavior#onTick}）。
     */
    default void onTick(final MioEntityRef entity, final long serverTick) {
    }

    default void onDamage(final MioEntityRef entity, final double damage) {
    }

    default void onDeath(final MioEntityRef entity) {
    }

    default boolean onInteract(final MioEntityRef entity, final MioPlayerRef player) {
        return false;
    }
}
