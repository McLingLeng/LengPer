package org.lengper.mio.runtime;

import org.junit.jupiter.api.Test;
import org.lengper.mio.api.scheduler.MioScheduledTask;
import org.lengper.mio.runtime.scheduler.DefaultMioScheduler;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code MioScheduler.runAtRegion} 区域调度 API 单元测试：
 * 宿主区域池派发、坐标携带、取消语义、异常隔离与不支持时的同步降级。
 */
class MioRegionSchedulerTest {

    /** 支持区域调度的假宿主：记录提交坐标并在调用线程立即执行（模拟区域池消费） */
    private static final class RecordingHost implements MioServerHost {
        final List<String> submissions = new CopyOnWriteArrayList<>();

        @Override
        public boolean submitRegionTask(final int chunkX, final int chunkZ, final Runnable task) {
            this.submissions.add(chunkX + "," + chunkZ);
            task.run();
            return true;
        }
    }

    /** 捕获但不立即执行的假宿主：模拟任务已入区域池、等待并行 Tick 阶段消费 */
    private static final class CapturingHost implements MioServerHost {
        Runnable captured;

        @Override
        public boolean submitRegionTask(final int chunkX, final int chunkZ, final Runnable task) {
            this.captured = task;
            return true;
        }
    }

    @Test
    void runAtRegionDispatchesToHostRegionPoolWithCoordinates() {
        final RecordingHost host = new RecordingHost();
        final DefaultMioScheduler scheduler = new DefaultMioScheduler(host);
        final AtomicBoolean ran = new AtomicBoolean(false);

        final MioScheduledTask handle = scheduler.runAtRegion("region_test", 8, -4, () -> ran.set(true));

        assertTrue(ran.get(), "任务应经宿主区域池执行");
        assertEquals(List.of("8,-4"), host.submissions, "应携带正确的区域坐标");
        assertNotNull(handle);
        assertTrue(handle.isAsync(), "区域任务标记为非主线程执行");
        assertFalse(handle.isCancelled());
        assertEquals("region_test", handle.ownerPluginId());
        scheduler.shutdown();
    }

    @Test
    void cancelledRegionTaskNeverRuns() {
        final CapturingHost host = new CapturingHost();
        final DefaultMioScheduler scheduler = new DefaultMioScheduler(host);
        final AtomicBoolean executed = new AtomicBoolean(false);

        final MioScheduledTask handle = scheduler.runAtRegion("cancel_region", 1, 2, () -> executed.set(true));
        handle.cancel();
        assertNotNull(host.captured, "任务应已进入宿主区域池");
        assertDoesNotThrow(() -> host.captured.run(), "已取消任务执行阶段应安全跳过");
        assertFalse(executed.get(), "已取消的区域任务不得执行");
        assertTrue(handle.isCancelled());
        scheduler.shutdown();
    }

    @Test
    void unsupportedHostFallsBackToMainThreadSyncTask() {
        final DefaultMioScheduler scheduler = new DefaultMioScheduler(MioServerHost.STANDALONE);
        final AtomicBoolean ran = new AtomicBoolean(false);

        final MioScheduledTask handle = scheduler.runAtRegion("fallback_test", 0, 0, () -> ran.set(true));

        assertFalse(ran.get(), "降级任务应等待主线程 Tick 再执行");
        assertFalse(handle.isAsync(), "降级后应为同步任务");
        scheduler.tick(1);
        assertTrue(ran.get(), "主线程 Tick 后降级任务应执行");
        scheduler.shutdown();
    }

    @Test
    void regionTaskExceptionIsolatedAndSubsequentTasksRun() {
        final RecordingHost host = new RecordingHost();
        final DefaultMioScheduler scheduler = new DefaultMioScheduler(host);

        assertDoesNotThrow(() -> scheduler.runAtRegion("boom", 0, 0, () -> {
            throw new IllegalStateException("boom");
        }), "区域任务异常不得向调度器外传播");

        final AtomicBoolean after = new AtomicBoolean(false);
        scheduler.runAtRegion("after_boom", 4, 4, () -> after.set(true));
        assertTrue(after.get(), "异常任务之后的区域任务应照常执行");
        scheduler.shutdown();
    }

    @Test
    void cancelAllCancelsPendingRegionTasks() {
        final CapturingHost host = new CapturingHost();
        final DefaultMioScheduler scheduler = new DefaultMioScheduler(host);
        final AtomicBoolean ran = new AtomicBoolean(false);

        final MioScheduledTask handle = scheduler.runAtRegion("cancel_all_region", 3, 3, () -> ran.set(true));
        assertEquals(1, scheduler.cancelAll("cancel_all_region"), "应取消 1 个待执行区域任务");
        assertTrue(handle.isCancelled());

        assertNotNull(host.captured);
        host.captured.run();
        assertFalse(ran.get(), "cancelAll 后区域池消费时不得执行");
        scheduler.shutdown();
    }
}
