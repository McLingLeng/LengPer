package org.lengper.mio.runtime.scheduler;

import org.lengper.mio.api.scheduler.MioScheduledTask;
import org.lengper.mio.api.scheduler.MioScheduler;
import org.lengper.mio.runtime.MioServerHost;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 澪式任务调度器：同步任务绑定 Minecraft 主线程 Tick 循环，异步任务利用 Java 25 虚拟线程高效执行。
 */
public final class DefaultMioScheduler implements MioScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Mio-Scheduler");

    private final AtomicLong nextTaskId = new AtomicLong(1);
    private final AtomicLong currentTick = new AtomicLong(0);
    private final List<SyncTask> syncTasks = new CopyOnWriteArrayList<>();
    private final List<AsyncTask> asyncTasks = new CopyOnWriteArrayList<>();
    private final List<RegionTask> regionTasks = new CopyOnWriteArrayList<>();
    private final MioServerHost host;
    private final ExecutorService virtualExecutor = Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("LengPer-Mio-Async-", 0).factory()
    );

    public DefaultMioScheduler(final MioServerHost host) {
        this.host = Objects.requireNonNull(host, "host");
    }

    public void tick(final long tickCount) {
        this.currentTick.set(tickCount);
        for (final SyncTask task : this.syncTasks) {
            if (task.isCancelled()) {
                this.syncTasks.remove(task);
                continue;
            }
            if (tickCount >= task.nextRunTick) {
                try {
                    task.runnable.run();
                } catch (Throwable t) {
                    LOGGER.error("Uncaught exception in Mio sync task #{} (owner={})", task.taskId, task.ownerPluginId, t);
                }
                if (task.periodTicks > 0 && !task.isCancelled()) {
                    task.nextRunTick = tickCount + task.periodTicks;
                } else {
                    task.cancel();
                    this.syncTasks.remove(task);
                }
            }
        }
    }

    public void shutdown() {
        this.syncTasks.forEach(SyncTask::cancel);
        this.syncTasks.clear();
        this.asyncTasks.forEach(AsyncTask::cancel);
        this.asyncTasks.clear();
        this.regionTasks.forEach(RegionTask::cancel);
        this.regionTasks.clear();
        this.virtualExecutor.shutdownNow();
    }

    @Override
    public MioScheduledTask runSync(final String ownerPluginId, final Runnable task) {
        return runSyncLater(ownerPluginId, 0, task);
    }

    @Override
    public MioScheduledTask runSyncLater(final String ownerPluginId, final long delayTicks, final Runnable task) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(task);
        final SyncTask scheduled = new SyncTask(
            this.nextTaskId.getAndIncrement(),
            ownerPluginId,
            this.currentTick.get() + Math.max(0, delayTicks),
            0,
            task
        );
        this.syncTasks.add(scheduled);
        return scheduled;
    }

    @Override
    public MioScheduledTask runSyncTimer(final String ownerPluginId, final long delayTicks, final long periodTicks, final Runnable task) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(task);
        if (periodTicks <= 0) {
            throw new IllegalArgumentException("periodTicks must be > 0");
        }
        final SyncTask scheduled = new SyncTask(
            this.nextTaskId.getAndIncrement(),
            ownerPluginId,
            this.currentTick.get() + Math.max(0, delayTicks),
            periodTicks,
            task
        );
        this.syncTasks.add(scheduled);
        return scheduled;
    }

    @Override
    public MioScheduledTask runAsync(final String ownerPluginId, final Runnable task) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(task);
        final long id = this.nextTaskId.getAndIncrement();
        final AsyncTask asyncTask = new AsyncTask(id, ownerPluginId);
        this.asyncTasks.add(asyncTask);
        final Future<?> future = this.virtualExecutor.submit(() -> {
            try {
                if (!asyncTask.isCancelled()) {
                    task.run();
                }
            } catch (Throwable t) {
                LOGGER.error("Uncaught exception in Mio async task #{} (owner={})", id, ownerPluginId, t);
            } finally {
                this.asyncTasks.remove(asyncTask);
            }
        });
        asyncTask.future = future;
        return asyncTask;
    }

    @Override
    public <T> CompletableFuture<T> supplyAsync(final String ownerPluginId, final Supplier<T> supplier) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(supplier);
        return CompletableFuture.supplyAsync(supplier, this.virtualExecutor);
    }

    @Override
    public MioScheduledTask runAtRegion(final String ownerPluginId, final int chunkX, final int chunkZ, final Runnable task) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(task);
        final long id = this.nextTaskId.getAndIncrement();
        final RegionTask regionTask = new RegionTask(id, ownerPluginId);
        this.regionTasks.add(regionTask);
        final boolean accepted = this.host.submitRegionTask(chunkX, chunkZ, () -> {
            try {
                if (regionTask.isCancelled()) {
                    return;
                }
                task.run();
            } catch (final Throwable t) {
                // 区域任务异常隔离：单插件任务失败不得中断并行调度阶段
                LOGGER.error("Uncaught exception in Mio region task #{} (owner={})", id, ownerPluginId, t);
            } finally {
                this.regionTasks.remove(regionTask);
            }
        });
        if (accepted) {
            return regionTask;
        }
        // 宿主不支持区域调度：安全降级为下一 Tick 主线程同步任务
        this.regionTasks.remove(regionTask);
        return runSync(ownerPluginId, task);
    }

    @Override
    public int cancelAll(final String ownerPluginId) {
        int cancelled = 0;
        for (final SyncTask task : this.syncTasks) {
            if (ownerPluginId.equals(task.ownerPluginId)) {
                task.cancel();
                this.syncTasks.remove(task);
                cancelled++;
            }
        }
        for (final AsyncTask task : this.asyncTasks) {
            if (ownerPluginId.equals(task.ownerPluginId)) {
                task.cancel();
                this.asyncTasks.remove(task);
                cancelled++;
            }
        }
        for (final RegionTask task : this.regionTasks) {
            if (ownerPluginId.equals(task.ownerPluginId)) {
                // 区域任务已进入宿主计算池队列，通过取消标记使其在执行前安全跳过
                task.cancel();
                cancelled++;
            }
        }
        return cancelled;
    }

    private static final class SyncTask implements MioScheduledTask {
        private final long taskId;
        private final String ownerPluginId;
        private long nextRunTick;
        private final long periodTicks;
        private final Runnable runnable;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        private SyncTask(final long taskId, final String ownerPluginId, final long nextRunTick, final long periodTicks, final Runnable runnable) {
            this.taskId = taskId;
            this.ownerPluginId = ownerPluginId;
            this.nextRunTick = nextRunTick;
            this.periodTicks = periodTicks;
            this.runnable = runnable;
        }

        @Override public long taskId() { return this.taskId; }
        @Override public String ownerPluginId() { return this.ownerPluginId; }
        @Override public boolean isAsync() { return false; }
        @Override public boolean isCancelled() { return this.cancelled.get(); }
        @Override public void cancel() { this.cancelled.set(true); }
    }

    private static final class AsyncTask implements MioScheduledTask {
        private final long taskId;
        private final String ownerPluginId;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private volatile Future<?> future;

        private AsyncTask(final long taskId, final String ownerPluginId) {
            this.taskId = taskId;
            this.ownerPluginId = ownerPluginId;
        }

        @Override public long taskId() { return this.taskId; }
        @Override public String ownerPluginId() { return this.ownerPluginId; }
        @Override public boolean isAsync() { return true; }
        @Override public boolean isCancelled() { return this.cancelled.get(); }
        @Override public void cancel() {
            this.cancelled.set(true);
            final Future<?> f = this.future;
            if (f != null) {
                f.cancel(true);
            }
        }
    }

    private static final class RegionTask implements MioScheduledTask {
        private final long taskId;
        private final String ownerPluginId;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        private RegionTask(final long taskId, final String ownerPluginId) {
            this.taskId = taskId;
            this.ownerPluginId = ownerPluginId;
        }

        @Override public long taskId() { return this.taskId; }
        @Override public String ownerPluginId() { return this.ownerPluginId; }
        @Override public boolean isAsync() { return true; }
        @Override public boolean isCancelled() { return this.cancelled.get(); }
        @Override public void cancel() { this.cancelled.set(true); }
    }
}
