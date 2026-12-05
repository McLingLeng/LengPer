package org.lengper.mio.api.interop;

import org.lengper.mio.api.MioKey;

import java.util.Optional;
import java.util.Set;

/**
 * 「传统插件 + 澪式插件 + 模组协议」全兼容互通桥。
 * <p>
 * 负责解决三大核心协同问题：
 * 1. 类加载互通（澪式导出包与 Bukkit/Paper 插件共享类解析）；
 * 2. 自定义内容互通（传统 Bukkit 插件可直接构造与识别澪式自定义物品、查询澪式方块）；
 * 3. 模组协议与事件协同（对接 Leaf 内建 LeavesProtocolManager 与 Bukkit PluginManager）。
 */
public interface MioInteropBridge {

    boolean isBukkitPluginPresent(String pluginName);

    Set<String> getBukkitPluginNames();

    Optional<Object> getBukkitPlugin(String pluginName);

    Set<String> getActiveModProtocolNamespaces();

    /**
     * 跨类加载器解析已导出的澪式类或服务端/插件共享类。
     */
    Optional<Class<?>> resolveSharedClass(String className);

    /**
     * 将澪式自定义物品 ID 实例化为原生 Bukkit {@code ItemStack}（返回 {@code Optional.empty()} 若当前运行在无 Bukkit 宿主的离线测试模式）。
     */
    Optional<Object> createNativeItemStack(MioKey itemId, int amount);

    /**
     * 从原生 Bukkit {@code ItemStack} 识别对应的澪式自定义物品 ID。
     */
    Optional<MioKey> identifyNativeItemStack(Object nativeItemStack);

    /**
     * 生成当前服务端的并和运行兼容诊断报告。
     */
    MioCompatibilityReport generateCompatibilityReport();
}
