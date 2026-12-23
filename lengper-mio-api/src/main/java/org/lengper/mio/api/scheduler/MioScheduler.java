package org.lengper.mio.api.scheduler;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * 澪式插件任务调度器：同步任务在 Minecraft 主线程按 Tick 精确调度，异步任务默认使用 Java 25 虚拟线程执行。
 */
public interface MioScheduler {

    MioScheduledTask runSync(String ownerPluginId, Runnable task);

    MioScheduledTask runSyncLater(String ownerPluginId, long delayTicks, Runnable task);

    MioScheduledTask runSyncTimer(String ownerPluginId, long delayTicks, long periodTicks, Runnable task);

    MioScheduledTask runAsync(String ownerPluginId, Runnable task);

    <T> CompletableFuture<T> supplyAsync(String ownerPluginId, Supplier<T> supplier);

    /**
     * 在插件声明的区域（4x4 区块空间分区）多核并行执行任务：计算阶段在宿主区域计算池执行，
     * 涉及世界状态的变更回主线程按时间预算提交，杜绝 MSPT 尖刺。
     * 宿主不支持或未激活区域调度时安全降级为 {@link #runSync}（下一 Tick 主线程执行）。
     */
    default MioScheduledTask runAtRegion(String ownerPluginId, int chunkX, int chunkZ, Runnable task) {
        return runSync(ownerPluginId, task);
    }

    int cancelAll(String ownerPluginId);
}
