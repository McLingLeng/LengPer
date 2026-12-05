package org.lengper.example.arcanetech.mixin;

import org.lengper.mio.api.mixin.MioAt;
import org.lengper.mio.api.mixin.MioCallbackInfo;
import org.lengper.mio.api.mixin.MioInject;
import org.lengper.mio.api.mixin.MioMixin;

import java.util.concurrent.atomic.AtomicLong;

/**
 * LengPer 自研声明式字节码织入示例（{@code @MioMixin}）。
 * 当服务端挂载 {@code -javaagent:lengper-agent-all.jar} 启动时生效；未挂载时优雅跳过。
 */
@MioMixin(value = "net.minecraft.server.MinecraftServer", priority = 100)
public final class ArcaneServerTickMixin {

    private static final AtomicLong OBSERVED_TICKS = new AtomicLong();

    private ArcaneServerTickMixin() {
    }

    @MioInject(method = "tickServer(Ljava/util/function/BooleanSupplier;)V", at = MioAt.HEAD)
    public static void onServerTickHead(final Object serverInstance, final Object shouldKeepTicking, final MioCallbackInfo ci) {
        OBSERVED_TICKS.incrementAndGet();
    }

    public static long observedTicks() {
        return OBSERVED_TICKS.get();
    }
}
