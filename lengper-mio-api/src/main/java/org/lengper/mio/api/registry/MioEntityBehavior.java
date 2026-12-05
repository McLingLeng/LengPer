package org.lengper.mio.api.registry;

/**
 * 自研类模组实体行为接口。
 */
public interface MioEntityBehavior {

    MioEntityBehavior NONE = new MioEntityBehavior() {};

    default void onSpawn(final MioEntityRef entity) {
    }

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
