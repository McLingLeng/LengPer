package org.lengper.server.compat;

import org.lengper.server.PaperPluginThreadMarshal;
import org.lengper.server.folia.LengPerFoliaBridge;

import java.util.Objects;

/**
 * LengPer 26.2 四生态统一兼容路由器（Spigot + Paper + Folia + Mio）：
 * 根据插件声明的运行模型自动选择最安全的调度通道，防止跨生态并发冲突导致服务端崩溃。
 */
public final class UnifiedPluginCompatRouter {

    public enum PluginEcosystem {
        SPIGOT,
        PAPER,
        FOLIA,
        MIO
    }

    private final PaperPluginThreadMarshal paperMarshal;
    private final LengPerFoliaBridge foliaBridge;

    public UnifiedPluginCompatRouter(
        final PaperPluginThreadMarshal paperMarshal,
        final LengPerFoliaBridge foliaBridge
    ) {
        this.paperMarshal = Objects.requireNonNull(paperMarshal, "paperMarshal");
        this.foliaBridge = Objects.requireNonNull(foliaBridge, "foliaBridge");
    }

    public void dispatchTask(
        final PluginEcosystem ecosystem,
        final int chunkX,
        final int chunkZ,
        final Runnable task
    ) {
        if (task == null) {
            return;
        }
        switch (ecosystem) {
            case FOLIA -> this.foliaBridge.executeAtRegion(chunkX, chunkZ, task);
            case SPIGOT, PAPER -> this.paperMarshal.offloadComputeThenSync(
                chunkX,
                chunkZ,
                () -> null,
                ignored -> task.run()
            );
            case MIO -> this.foliaBridge.executeAtRegion(chunkX, chunkZ, task);
        }
    }
}
