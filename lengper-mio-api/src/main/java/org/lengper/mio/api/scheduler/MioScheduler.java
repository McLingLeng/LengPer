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

    int cancelAll(String ownerPluginId);
}
