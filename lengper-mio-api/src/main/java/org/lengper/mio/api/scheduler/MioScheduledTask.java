package org.lengper.mio.api.scheduler;

/**
 * 澪式调度任务句柄。
 */
public interface MioScheduledTask {

    long taskId();

    String ownerPluginId();

    boolean isAsync();

    boolean isCancelled();

    void cancel();
}
