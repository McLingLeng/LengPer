package org.lengper.mio.runtime.multicore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.atomic.AtomicLong;

/**
 * LengPer 26.2 服务端空间分区并行 Tick 引擎（打破服务端单核 Tick 瓶颈，防止重型科技服卡顿）：
 * <ul>
 *   <li>将活跃的澪式机器/方块按 4x4 区块（Region）进行空间分区，互不相连的区域在多核 {@link ForkJoinPool} 上并行计算；</li>
 *   <li>所有涉及原版世界状态的修改均推入无锁主线程提交队列，并受单 Tick 时间预算严格限制，杜绝 MSPT 尖刺。</li>
 * </ul>
 */
public final class MioParallelTickScheduler implements AutoCloseable {

    private final ForkJoinPool computePool;
    private final int workers;
    private final Map<Long, List<Runnable>> regionTasks = new ConcurrentHashMap<>();
    private final Queue<Runnable> mainThreadCommitQueue = new ConcurrentLinkedQueue<>();
    private final AtomicLong lastParallelTickNanos = new AtomicLong();
    private final AtomicLong totalTicksExecuted = new AtomicLong();
    private volatile long mainThreadBudgetNanos = 15_000_000L; // 15ms max budget per tick

    public MioParallelTickScheduler(final int workers) {
        this.workers = Math.max(2, workers);
        this.computePool = new ForkJoinPool(
            this.workers,
            ForkJoinPool.defaultForkJoinWorkerThreadFactory,
            null,
            true
        );
    }

    public static long regionKey(final int chunkX, final int chunkZ) {
        final int rx = chunkX >> 2;
        final int rz = chunkZ >> 2;
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    public void submitRegionTask(final int chunkX, final int chunkZ, final Runnable task) {
        this.regionTasks.computeIfAbsent(regionKey(chunkX, chunkZ), ignored -> new ArrayList<>()).add(task);
    }

    public void enqueueMainThreadCommit(final Runnable commitTask) {
        this.mainThreadCommitQueue.add(commitTask);
    }

    /**
     * 并行执行所有空间分区的计算任务，并在主线程按时间预算安全提交世界状态变更。
     */
    public int tickAndDrain() {
        final long start = System.nanoTime();
        if (!this.regionTasks.isEmpty()) {
            final List<ForkJoinTask<?>> futures = new ArrayList<>(this.regionTasks.size());
            for (final List<Runnable> tasks : this.regionTasks.values()) {
                futures.add(this.computePool.submit(() -> {
                    for (final Runnable r : tasks) {
                        r.run();
                    }
                }));
            }
            for (final ForkJoinTask<?> f : futures) {
                f.join();
            }
            this.regionTasks.clear();
        }
        this.lastParallelTickNanos.set(System.nanoTime() - start);
        this.totalTicksExecuted.incrementAndGet();

        int committed = 0;
        final long deadline = System.nanoTime() + this.mainThreadBudgetNanos;
        while (System.nanoTime() < deadline) {
            final Runnable next = this.mainThreadCommitQueue.poll();
            if (next == null) {
                break;
            }
            next.run();
            committed++;
        }
        return committed;
    }

    public int workers() { return this.workers; }
    public long lastParallelTickNanos() { return this.lastParallelTickNanos.get(); }
    public long totalTicksExecuted() { return this.totalTicksExecuted.get(); }
    public int pendingMainThreadCommits() { return this.mainThreadCommitQueue.size(); }

    public void setMainThreadBudgetNanos(final long budgetNanos) {
        this.mainThreadBudgetNanos = Math.max(1_000_000L, budgetNanos);
    }

    @Override
    public void close() {
        this.regionTasks.clear();
        this.mainThreadCommitQueue.clear();
        this.computePool.shutdownNow();
    }
}
