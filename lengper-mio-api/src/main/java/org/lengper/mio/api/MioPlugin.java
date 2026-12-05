package org.lengper.mio.api;

/**
 * 自研「澪式插件」（Mio Plugin）主入口接口。
 * <p>
 * 澪式插件是一种兼具「模组级底层扩展能力」与「Bukkit/Paper 插件生态完全互通性」的新型服务端扩展形态。
 * 每个澪式插件需在其 JAR 根目录提供 {@code mio.json} 清单文件，并指定实现本接口的入口类。
 */
public interface MioPlugin {

    /**
     * 预引导阶段：可在此时注册自研字节码转换器（{@link org.lengper.mio.api.bytecode.MioBytecodeTransformer}）。
     */
    default void onPreBootstrap(final MioBootstrapContext context) {
    }

    /**
     * 引导阶段：在 Minecraft 核心 Bootstrap 之后、世界加载之前触发。
     */
    default void onBootstrap(final MioBootstrapContext context) {
    }

    /**
     * 内容注册阶段（类模组注册表阶段）：
     * 在此集中注册自定义物品、方块、实体、配方、附魔、数据组件与自定义网络通道。
     */
    default void onRegisterContent(final MioContentContext context) {
    }

    /**
     * 通用初始化阶段：注册表已就绪，可用于初始化跨插件协作与服务暴露。
     */
    default void onCommonSetup(final MioPluginContext context) {
    }

    /**
     * 启用阶段：与传统 Bukkit/Paper 插件并和运行，开始响应事件、指令与交互。
     */
    void onEnable(final MioPluginContext context);

    /**
     * 服务端启动完毕阶段：所有世界、传统插件与澪式插件均已加载完成。
     */
    default void onServerStarted(final MioPluginContext context) {
    }

    /**
     * 主线程每 Tick 回调（每秒 20 次，请避免耗时阻塞操作）。
     */
    default void onTick(final long tickCount) {
    }

    /**
     * 热重载回调：当管理员执行 {@code /mio reload} 时触发。
     */
    default void onReload(final MioPluginContext context) {
    }

    /**
     * 卸载/停服阶段：释放资源（事件、注册表条目、调度任务与服务将由引擎自动兜底回收）。
     */
    default void onDisable(final MioPluginContext context) {
    }
}
