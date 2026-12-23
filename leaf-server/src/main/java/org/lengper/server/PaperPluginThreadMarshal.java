package org.lengper.server;

import org.lengper.mio.runtime.multicore.MioParallelTickScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Paper/Bukkit 旧时代单核插件与 LengPer 多核核心的“线程隔离与多核卸载桥梁”：
 * <ul>
 *   <li><b>对旧插件保持绝对单核幻觉</b>：所有 Bukkit 事件、实体/方块读写回调均严格按顺序在主 Tick 线程执行，杜绝 {@code AsyncCatcher} 与并发崩溃；</li>
 *   <li><b>由核心将重计算自动引导至多核</b>：插件触发的寻路、区域扫描、数据序列化等重负载可透明卸载至 {@link MioParallelTickScheduler} 多核计算池，算完后再安全投递回主线程。</li>
 * </ul>
 */
public final class PaperPluginThreadMarshal {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-ThreadMarshal");

    private final MioParallelTickScheduler parallelScheduler;
    private final Queue<Runnable> mainThreadPluginCallbacks = new ConcurrentLinkedQueue<>();
    private volatile long callbackBudgetNanos = 5_000_000L; // 5ms max per tick for legacy plugin callbacks

    public PaperPluginThreadMarshal(final MioParallelTickScheduler parallelScheduler) {
        this.parallelScheduler = Objects.requireNonNull(parallelScheduler, "parallelScheduler");
    }

    /**
     * 将旧插件触发的重计算任务引导至 LengPer 多核计算池，并在完成后自动切回单核主线程执行 Bukkit 回调。
     */
    public <T> CompletableFuture<T> offloadComputeThenSync(
        final int chunkX,
        final int chunkZ,
        final Supplier<T> multiCoreCompute,
        final Consumer<T> mainThreadPluginCallback
    ) {
        final CompletableFuture<T> future = new CompletableFuture<>();
        this.parallelScheduler.submitRegionTask(chunkX, chunkZ, () -> {
            try {
                final T result = multiCoreCompute.get();
                this.mainThreadPluginCallbacks.add(() -> {
                    try {
                        if (mainThreadPluginCallback != null) {
                            mainThreadPluginCallback.accept(result);
                        }
                        future.complete(result);
                    } catch (final Throwable t) {
                        future.completeExceptionally(t);
                    }
                });
            } catch (final Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    /**
     * 在主 Tick 线程按时间预算安全排空所有待执行的 Paper/Bukkit 插件回调。
     */
    public int drainMainThreadCallbacks() {
        int executed = 0;
        final long deadline = System.nanoTime() + this.callbackBudgetNanos;
        while (System.nanoTime() < deadline) {
            final Runnable next = this.mainThreadPluginCallbacks.poll();
            if (next == null) {
                break;
            }
            try {
                next.run();
            } catch (final Throwable t) {
                // 单个旧插件回调异常不得中断本 Tick 的回调排空，更不得炸穿主 Tick 循环
                LOGGER.error("Uncaught exception in legacy plugin main-thread callback", t);
            }
            executed++;
        }
        return executed;
    }

    public int pendingCallbacks() {
        return this.mainThreadPluginCallbacks.size();
    }

    public void setCallbackBudgetNanos(final long budgetNanos) {
        this.callbackBudgetNanos = Math.max(500_000L, budgetNanos);
    }
}
