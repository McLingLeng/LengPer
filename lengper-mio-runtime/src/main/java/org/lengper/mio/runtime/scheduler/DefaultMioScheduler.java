package org.lengper.mio.runtime.scheduler;

import org.lengper.mio.api.scheduler.MioScheduledTask;
import org.lengper.mio.api.scheduler.MioScheduler;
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
    private final ExecutorService virtualExecutor = Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("LengPer-Mio-Async-", 0).factory()
    );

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
}
