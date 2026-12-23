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

    /**
     * 类模组 BlockEntity 定时 Tick 回调（按 {@link MioBlockDefinition#tickInterval()} 调度）。
     *
     * <p><b>线程契约（多核）</b>：LengPer 将本 Tick 到期的方块按 4x4 区块空间分区，
     * 在多核区域计算池并行执行本回调。实现只可读写 {@link MioBlockContext#blockEntityData()}
     * 与只读注册表内容；<b>禁止</b>直接调用 Bukkit / 世界 / 实体 API——此类交互
     * 由主线程单核阶段统一处理。违反契约将触发异步访问异常（AsyncCatcher）。</p>
     */
    default void onTick(final MioBlockContext context) {
    }

    default void onRedstoneChange(final MioBlockContext context, final int oldPower, final int newPower) {
    }
}
