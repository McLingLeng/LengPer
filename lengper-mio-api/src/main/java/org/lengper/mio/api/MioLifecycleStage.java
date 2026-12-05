package org.lengper.mio.api;

/**
 * 澪式插件（Mio Plugin）的类模组多阶段生命周期。
 * 模拟模组加载器与服务端插件加载器的协同启动流程，确保与 Bukkit/Paper 插件和模组协议无缝并存。
 */
public enum MioLifecycleStage {
    /** 引擎尚未初始化 */
    UNINITIALIZED,
    /** 预引导阶段：扫描 mio-plugins/、解析依赖拓扑、注册自研字节码转换器 */
    PRE_BOOTSTRAP,
    /** 引导阶段：Minecraft Bootstrap 完成之后执行，准备早期扩展与钩子 */
    BOOTSTRAP,
    /** 内容注册阶段：注册自定义物品、方块、实体、配方、附魔、数据组件与协议通道 */
    REGISTRY_REGISTER,
    /** 通用初始化阶段：与 Bukkit STARTUP 插件同步执行跨插件绑定 */
    COMMON_SETUP,
    /** 服务端启动与插件启用阶段：与 Bukkit POSTWORLD 插件协同启用并激活互通桥 */
    SERVER_STARTING,
    /** 服务端完全就绪，进入正常 Tick 循环 */
    SERVER_STARTED,
    /** 正在关闭并清理所有澪式插件资源 */
    STOPPING,
    /** 已完全停止 */
    STOPPED
}
