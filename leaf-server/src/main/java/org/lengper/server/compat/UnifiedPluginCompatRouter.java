package org.lengper.server.compat;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.lengper.server.PaperPluginThreadMarshal;
import org.lengper.server.folia.LengPerFoliaBridge;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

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
    /** 插件生态检测缓存（描述符运行期不可变，按插件名判定一次后复用） */
    private final Map<String, PluginEcosystem> ecosystemCache = new ConcurrentHashMap<>();

    public UnifiedPluginCompatRouter(
        final PaperPluginThreadMarshal paperMarshal,
        final LengPerFoliaBridge foliaBridge
    ) {
        this.paperMarshal = Objects.requireNonNull(paperMarshal, "paperMarshal");
        this.foliaBridge = Objects.requireNonNull(foliaBridge, "foliaBridge");
    }

    /**
     * 按插件声明的运行模型判定其生态：
     * <ul>
     *   <li>内建宿主 {@code LengPerMioCore} → {@link PluginEcosystem#MIO}；</li>
     *   <li>原始描述符声明 {@code folia-supported: true} → {@link PluginEcosystem#FOLIA}
     *       （Paper 26.2 API 不解析该字段，这里自行读取 plugin.yml / paper-plugin.yml）；</li>
     *   <li>携带 {@code paper-plugin.yml} → {@link PluginEcosystem#PAPER}；</li>
     *   <li>其余标准 Bukkit 插件 → {@link PluginEcosystem#SPIGOT}
     *       （与 PAPER 同走旧插件主线程编排通道，行为语义等价）。</li>
     * </ul>
     */
    public PluginEcosystem detectEcosystem(final Plugin plugin) {
        if (plugin == null) {
            return PluginEcosystem.SPIGOT;
        }
        if ("LengPerMioCore".equals(plugin.getName())) {
            return PluginEcosystem.MIO;
        }
        return this.ecosystemCache.computeIfAbsent(plugin.getName(), ignored -> detectFromDescriptor(plugin));
    }

    private static PluginEcosystem detectFromDescriptor(final Plugin plugin) {
        if (readBooleanFlag(plugin, "plugin.yml", "folia-supported")
            || readBooleanFlag(plugin, "paper-plugin.yml", "folia-supported")) {
            return PluginEcosystem.FOLIA;
        }
        try {
            if (plugin.getResource("paper-plugin.yml") != null) {
                return PluginEcosystem.PAPER;
            }
        } catch (final Throwable ignored) {
            // 描述符读取失败时按最保守的 SPIGOT 主线程模型处理
        }
        return PluginEcosystem.SPIGOT;
    }

    private static boolean readBooleanFlag(final Plugin plugin, final String descriptor, final String key) {
        try (final InputStream in = plugin.getResource(descriptor)) {
            if (in == null) {
                return false;
            }
            final YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return yaml.getBoolean(key, false);
        } catch (final Throwable t) {
            return false;
        }
    }

    /**
     * 任务派发主入口：按插件声明生态自动选择最安全的调度通道。
     * <ul>
     *   <li>{@code SPIGOT} / {@code PAPER} → 旧插件线程隔离编排（多核卸载计算 → 主线程回调，保持绝对单核幻觉）；</li>
     *   <li>{@code FOLIA} / {@code MIO} → 区域并行调度（4x4 区块分区多核计算 + 主线程预算内提交）。</li>
     * </ul>
     * 调用方可通过 {@code Bukkit.getServicesManager().load(UnifiedPluginCompatRouter.class)} 获取本路由器。
     */
    public void dispatchForPlugin(final Plugin plugin, final int chunkX, final int chunkZ, final Runnable task) {
        this.dispatchTask(this.detectEcosystem(plugin), chunkX, chunkZ, task);
    }

    /**
     * 转换层：引导单核旧插件的重计算进入多核多线程——计算阶段在区域计算池（ForkJoin 多核）执行，
     * 结果回调自动切回主线程按时间预算执行，全程保持旧插件绝对单核幻觉。
     * 这就是"单核插件经转换层享受多核多线程技术"的正式入口。
     *
     * @param plugin           发起计算的旧插件（生态无关：计算一律进多核池、回调一律回主线程）
     * @param chunkX           任务关联区块 X（决定并行分区）
     * @param chunkZ           任务关联区块 Z（决定并行分区）
     * @param multiCoreCompute 多核计算体（在区域计算池执行，禁止触碰 Bukkit / 世界 API）
     * @param mainThreadCallback 计算完成后的主线程回调（唯一允许操作旧插件状态的位置）
     */
    public <T> CompletableFuture<T> offloadComputeForPlugin(
        final Plugin plugin,
        final int chunkX,
        final int chunkZ,
        final Supplier<T> multiCoreCompute,
        final Consumer<T> mainThreadCallback
    ) {
        Objects.requireNonNull(multiCoreCompute, "multiCoreCompute");
        // 生态判定结果用于缓存预热与后续按插件计量；计算/回调通道对四生态统一
        this.detectEcosystem(plugin);
        return this.paperMarshal.offloadComputeThenSync(chunkX, chunkZ, multiCoreCompute, mainThreadCallback);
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
