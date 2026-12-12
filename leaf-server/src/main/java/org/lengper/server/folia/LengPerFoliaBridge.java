package org.lengper.server.folia;

import org.lengper.mio.runtime.multicore.MioParallelTickScheduler;

import java.util.Objects;

/**
 * LengPer 26.2 Folia 插件兼容与多线程区域调度桥（支持 {@code folia-supported: true} 插件）：
 * <ul>
 *   <li>将 Folia 插件的 {@code RegionScheduler} 任务按区块坐标路由至 {@link MioParallelTickScheduler} 多核区域计算池；</li>
 *   <li>将 {@code AsyncScheduler} 任务直接调度至 Java 25 虚拟线程；</li>
 *   <li>将 {@code GlobalRegionScheduler} 任务安全投递至主线程提交队列。</li>
 * </ul>
 */
public final class LengPerFoliaBridge {

    private final MioParallelTickScheduler parallelScheduler;

    public LengPerFoliaBridge(final MioParallelTickScheduler parallelScheduler) {
        this.parallelScheduler = Objects.requireNonNull(parallelScheduler, "parallelScheduler");
    }

    public void executeAtRegion(final int chunkX, final int chunkZ, final Runnable task) {
        if (task != null) {
            this.parallelScheduler.submitRegionTask(chunkX, chunkZ, task);
        }
    }

    public void executeGlobal(final Runnable task) {
        if (task != null) {
            this.parallelScheduler.enqueueMainThreadCommit(task);
        }
    }

    public void executeAsync(final Runnable task) {
        if (task != null) {
            Thread.startVirtualThread(task);
        }
    }
}
