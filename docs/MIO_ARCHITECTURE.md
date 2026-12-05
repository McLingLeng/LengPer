# LengPer 26.2 自研「澪式插件」（Mio Plugin）引擎架构设计

本文档详细阐述 **LengPer 26.2** 核心如何在 **Leaf 26.2 / Paper 26.2 / Minecraft 26.2** 之上，零第三方 ModLoader 依赖地构建一套类模组能力与传统插件生态深度融合的扩展体系。

---

## 1. 总体分层架构

```text
+-------------------------------------------------------------------------+
|                    客户端生态（原版 26.2 / 模组客户端协议）                  |
+------------------------------------+------------------------------------+
                                     | Custom Payload / Leaves Protocol
+------------------------------------v------------------------------------+
|              LengPer 26.2 Server Core (基于 Winds-Studio/Leaf 26.2)       |
|                                                                         |
|  +-----------------------------+    +--------------------------------+  |
|  |   传统插件生态 (plugins/)    |    |  自研澪式插件生态 (mio-plugins/) |  |
|  | Bukkit / Spigot / Paper /   |<-->|  *.mio.jar (含 mio.json 清单)   |  |
|  | Purpur / Leaf 26.2 插件     |    |  MioPlugin 生命周期实现         |  |
|  +--------------+--------------+    +---------------+----------------+  |
|                 |                                   |                   |
|     +-----------v-----------------------------------v------------+      |
|     |             LengPer 双向互通与宿主桥接层 (org.lengper.server) |      |
|     |  - LengPerBootstrap       : 7 阶段生命周期总控              |      |
|     |  - LengPerMioHost         : Paper/NMS/PDC/Recipe/Protocol  |      |
|     |  - LengPerBukkitEventBridge: Bukkit <-> Mio 事件互发       |      |
|     |  - LengPerContentListener : 物品/方块/实体世界交互分发       |      |
|     +---------------------------+--------------------------------+      |
|                                 |                                       |
|     +---------------------------v--------------------------------+      |
|     |         自研澪式引擎运行时 (lengper-mio-runtime)             |      |
|     |  MioManifestParser | MioDependencyResolver (Kahn 拓扑排序)   |      |
|     |  MioClassLoaderGraph + MioClassLoader (隔离/共享/ASM 转换)   |      |
|     |  DefaultMioTransformerRegistry (ASM 9.10.1 + 审计日志)      |      |
|     |  DefaultMioRegistryManager (6 类内容注册表 + 自动冻结/回收)   |      |
|     |  DefaultMioEventBus | DefaultMioServiceBus | MioScheduler  |      |
|     +------------------------------------------------------------+      |
+-------------------------------------------------------------------------+
```

---

## 2. 七阶段确定性生命周期与 Leaf 26.2 挂接点

LengPer 在不破坏任何 Minecraft / Paper / Leaf 补丁的前提下，将澪式插件引擎精确嵌入服务端启动与运行全周期：

| 阶段 (`MioLifecycleStage`) | 触发挂接点 | 核心职责 |
| :--- | :--- | :--- |
| `PRE_BOOTSTRAP` | `LeafConfig.loadConfig()` | 扫描 `mio-plugins/*.mio.jar`，解析 `mio.json`，执行 MC `26.2` 严格版本锁与拓扑依赖排序，构建 `MioClassLoaderGraph`，注册并激活 ASM 字节码转换器，回调 `onPreBootstrap` |
| `BOOTSTRAP` | `ConfigModule.loadAfterBootstrap()` | 通过 `SharedConstants.getCurrentVersion().id()` 二次强断言服务端为 `26.2`，回调 `onBootstrap` |
| `REGISTER_CONTENT` | `CraftServer` 构造末尾（`LeavesProtocolManager.init()` 之后） | 注册 `MioEngine` 服务至 `ServicesManager`，开放可写注册表，触发所有澪式插件 `onRegisterContent`，完成后冻结静态结构并同步配方至 Bukkit |
| `COMMON_SETUP` | `CraftServer#enablePlugins(STARTUP)` | 与 `STARTUP` 阶段传统插件协同完成跨插件共享对象初始化，回调 `onCommonSetup` |
| `ENABLE` | `CraftServer#enablePlugins(POSTWORLD)` | 注册 `LengPerContentListener` 与 `LengPerBukkitEventBridge`，按依赖顺序启用所有澪式插件，回调 `onEnable` |
| `RUNNING` | `CraftServer#enablePlugins(POSTWORLD)` 末尾 & `LeavesProtocolManager.handleTick` | 触发 `onServerStarted`；每 Tick 驱动可 Tick 自定义方块（BlockEntity）、自定义实体与 `MioScheduler` 定时任务 |
| `STOPPED` | `CraftServer#disablePlugins()` | 按依赖逆序调用 `onDisable`，自动回收所有事件监听器、注册表条目、服务、网络通道、定时任务并关闭独立 `MioClassLoader` |

---

## 3. 自研隔离 + 共享类加载图（`MioClassLoaderGraph`）

为了同时避免“所有插件混在一个类加载器导致依赖冲突”与“完全隔离无法互相调用 API”两大痛点，LengPer 自研了带包级访问控制的类加载图：

1. **包导出机制（`exports`）**：插件在 `mio.json` 中显式声明 `"exports": ["org.example.api"]`，仅导出包内的类对其他澪式插件可见，内部实现包天然隔离。
2. **类解析顺序**：
   - `java.*` / `javax.*` / `jdk.*` / `sun.*` / `org.lengper.mio.api.*` / `org.bukkit.*` / `io.papermc.*` / `net.kyori.*` → 委派服务端父类加载器；
   - 当前 `.mio.jar` 内部字节码 → 由自身 `MioClassLoader` 加载（并经过 ASM 转换管线）；
   - 其他已加载澪式插件声明在 `exports` 中的包 → 通过 `MioClassLoaderGraph` 跨插件精确解析；
   - 传统 Bukkit/Paper 插件导出的类 → 通过 `LengPerMioHost#resolveHostSharedClass` 查询 Paper 26.2 的 `PaperPluginClassLoaderStorage#getGlobalGroup()`。

---

## 4. 双层字节码增强架构：Pre-Main JVM Agent (`lengper-agent`) + 加载期 ASM 管线

LengPer 提供与主流 ModLoader 同等能力、且 100% 自研的双层字节码织入体系：

### 4.1 Pre-Main JVM Agent（`lengper-agent-all.jar`，类加载前织入 `net.minecraft.*`）
启动时附带 `-javaagent:lengper-agent-all.jar` 后，`LengPerAgent#premain` 在 Minecraft/Paper 主类加载前即向 JVM `Instrumentation` 注册 `LengPerPreMainTransformer`：
- **零类加载静态扫描（`MioMixinScanner`）**：仅用 ASM `ClassReader` 扫描 `mio-plugins/*.mio.jar` 中的 `.mio.aw` 与 `@MioMixin` 注解元数据，绝不提前加载业务类。
- **自研 AccessWidener（`MioAccessWidener`）**：解析 `mio-aw v1` 语法（`accessible` / `extendable` / `mutable` 作用于 class/method/field），在目标类加载前放宽可见性与 `final` 限制。
- **自研声明式织入器（`MioMixinWeaver`）**：
  - `@MioInject(at = HEAD / RETURN, cancellable = true)`：多插件按 `priority` 升序组合织入同一方法，支持中途取消并覆盖返回值；
  - `@MioRedirect(targetOwner / targetName / targetDesc)`：重定向方法体内任意外部调用点；
  - `@MioAccessor(field / mutable)`：自动放宽目标私有/final 字段供外部直接读写；
  - 所有注入回调通过引导类加载器上的 `LengPerAgentBridge` + `MethodHandles.Lookup` 跨 `MioClassLoader` 派发，并在 `/mio reload` 时自动重绑定新类加载器。

### 4.2 类加载期 ASM 9.10.1 转换管线（`MioBytecodeTransformer`）
- 面向澪式插件自身加载域的细粒度转换器，无需 `-javaagent` 即可工作；受保护核心包默认拒绝拦截，每次转换写入不可变 `MioTransformRecord` 审计日志。

---

## 5. 类模组内容、持久化、虚拟数据包与能力生态

- **自定义物品（`MioItemDefinition`）**：映射为原版 `ItemStack` + `CustomModelData` + Adventure `Component` 名称/Lore + `PersistentDataContainer` 标记（`lengper:mio_item_id`），同时支持最大堆叠数（MC 26.2 `setMaxStackSize`）与右键使用/挖掘/攻击回调。
- **自定义方块（`MioBlockDefinition` + `LengPerChunkPersistence`）**：放置时自动在 `LengPerMioHost` 建立世界坐标（`MioBlockPos`）与 `blockEntityData` 状态表，并**原子序列化写入 Paper `Chunk#getPersistentDataContainer()`**（随 `.mca` 区域文件持久落盘）；区块卸载时刷盘并暂停 Tick（零 TPS 浪费）；内置活塞推拉迁移/不可推动锁（`immovable`）、爆炸抗性与掉落、防烧毁/防融化/防末影人搬运完整物理保护。
- **自定义实体（`MioEntityDefinition`）**：基于原版实体承载属性与 `lengper:mio_entity_id` PDC，开服及 `EntitiesLoadEvent` 自动恢复追踪列表。
- **虚拟数据包自动挂载（`LengPerVirtualDataPackMount`）**：通过 `PaperDatapackRegistrar` 钩子自动将含 `data/` 目录的 `.mio.jar` 作为内置数据包挂载至 MC 26.2 `PackRepository`（缺省自动生成 MC 26.2 `max_format: 107, min_format: [107, 1]` 的 `pack.mcmeta`），原生解锁世界生成、生物群系、维度、战利品表、标签与数据驱动附魔。
- **标准能力体系（`MioCapability`）与声明式机器 GUI（`MioGuiDefinition`）**：提供按 `MioDirection` 查询的 `ENERGY` / `FLUID` / `ITEMS` 标准接口及 `SimpleMioEnergyStorage`；`LengPerGuiManager` 基于 Paper `Inventory` 自动托管机器容器防盗取与周期性刷新。
- **热重载透明服务代理（`DefaultMioServiceBus`）**：接口类型服务自动包裹动态 `Proxy`，即使 Bukkit 插件在启动期缓存了服务引用，在 `/mio reload` 后也能原子无感切换至新实例。
- **客户端解耦的注册表快照通道（`lengper:registry_sync`）**：任何客户端或同步协议均可按需拉取 `MioRegistrySnapshot` JSON（items/blocks/entities/enchantments/dataComponents/channels/virtualDataPacks），不锁死单一客户端假设。
