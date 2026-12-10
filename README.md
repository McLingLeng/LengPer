# LengPer 26.2 — 基于 Leaf 26.2 与自研「澪式插件」引擎的 Minecraft 服务端核心

> **固定锁定版本：Minecraft `26.2`** ｜ **上游基线：`Winds-Studio/Leaf` (`ver/26.2`, Java 25, Paperweight 2.0)** ｜ **核心特色：100% 自研类模组「澪式插件」（Mio Plugin）系统，与传统 Bukkit/Spigot/Paper/Leaf 插件及模组协议生态完全并和运行**

---

## 核心定位与设计理念

**LengPer** 是在高性能服务端核心 **Leaf 26.2**（Paper 26.2 / Purpur / Gale / Leaves Protocol 生态）之上深度演进的 Minecraft `26.2` 专属服务端核心。  
LengPer 不依赖 Forge / NeoForge / Fabric / Mixin 等第三方 ModLoader 壳子，而是从零完整自研了 **「澪式插件」（Mio Plugin）引擎**，使服务端同时具备：

1. **完整保留 Leaf 26.2 生态与性能**：无缝兼容所有 Bukkit / Spigot / Paper / Purpur / Leaf 26.2 插件以及 Leaves 客户端模组协议（`LeavesProtocolManager`），`ServerBuildInfo#isBrandCompatible` 同时声明兼容 `Paper`、`Purpur`、`Gale`、`Pufferfish`、`Leaf` 与 `LengPer`。
2. **ModLoader 级底层扩展能力（100% 自研，零第三方 Mixin/Forge/Fabric 依赖）**：
   - **Pre-Main JVM 字节码织入 Agent（`lengper-agent`）**：通过 `-javaagent:lengper-agent-all.jar` 在 `net.minecraft.*` 加载前即生效，内置自研 **AccessWidener（`.mio.aw`）** 与 **声明式 `@MioMixin` / `@MioInject` / `@MioRedirect` / `@MioAccessor` 织入器**，多插件按优先级可组合注入同一目标方法，且跨 `MioClassLoader` 零报错。
   - **区块级原生持久化与完整物理保护（`LengPerChunkPersistence`）**：自定义方块与 `blockEntityData` 直接原子写入 Paper 原生 `Chunk#getPersistentDataContainer()`（存入 `.mca` 存档）；卸载区块暂停 Tick（零 TPS 浪费）；实体通过 `EntitiesLoadEvent` 自动重追踪；内置活塞推拉迁移/禁止、爆炸抗性与自定义掉落、火焰/融化/末影人全量保护。
   - **虚拟数据包自动挂载（`LengPerVirtualDataPackMount`）**：自动扫描每个 `.mio.jar` 内的 `data/` 目录并原生挂载至 Minecraft 26.2 `PackRepository`（缺省自动补齐 MC 26.2 `min_format: [107, 1]` / `max_format: 107` 的 `pack.mcmeta`），原生解锁自定义世界生成、生物群系、维度、战利品表、标签与数据驱动附魔。
   - **标准能力体系（`MioCapability`）与机器容器界面（`MioGuiDefinition`）**：提供按朝向查询的 `ENERGY` / `FLUID` / `ITEMS` 标准接口及开箱即用的 `SimpleMioEnergyStorage`，以及基于 Paper `Inventory` 的声明式机器 GUI 引擎（自动定时刷新进度条/能量槽）。
   - **自研隔离+共享类加载图（`MioClassLoaderGraph`）+ 热重载透明服务代理**：每个 `.mio.jar` 拥有独立类加载沙箱并按 `exports` 精确导出；跨生态服务自动包裹动态代理，`/mio reload` 后传统 Bukkit 插件缓存的服务引用原子无感切换，不泄漏旧类加载器。
   - **客户端解耦的注册表同步接口（`MioRegistrySnapshot` & `lengper:registry_sync`）**：服务端不绑定任何特定客户端假设，随时可对接自定义客户端协议、数据包或资源包方案。
   - **严格 26.2 版本锁（`MioVersionGuard`）**：从引导期到插件清单解析期强制校验 Minecraft `26.2`，杜绝跨版本 ABI 静默破坏。
3. **跨生态零摩擦并和运行（Coexistence & Interop）**：
   - **统一事件总线 + Bukkit 双向桥接（`LengPerBukkitEventBridge`）**：支持 `@MioSubscribe` 注解与 Lambda 订阅、6 级 Bukkit 对齐优先级（`LOWEST` → `MONITOR`）、`ignoreCancelled` 与取消传播。
   - **跨生态服务总线（`MioServiceBus` ⇄ Bukkit `ServicesManager`）**：澪式插件注册的服务会自动镜像至 Bukkit `ServicesManager`，传统插件也可通过 `Bukkit.getMioEngine()` 直接读取澪式内容与服务。
   - **热重载与资源自动兜底回收**：单个或全部澪式插件支持 `/mio reload`，禁用或卸载时自动清理其事件监听器、注册表条目、服务、网络通道与虚拟线程调度任务。

---

## 项目模块结构

```text
LengPer/
├── lengper-mio-api/              # 自研澪式插件公共 API / SDK（96 个 Java 25 源文件：含 mixin / capability / gui / sync / client）
├── lengper-agent/                # 服务端 Pre-Main JVM Agent（-javaagent:lengper-agent-all.jar，AccessWidener + @MioMixin 织入）
├── lengper-mio-runtime/          # 自研澪式插件引擎运行时（含资产打包流式分发、热重载透明服务代理与 JUnit 6 端到端测试）
├── lengper-client/               # 100% 自研 LengPer 26.2 专属客户端核心（-javaagent:lengper-client-all.jar，多核引擎 + 进服 CAS 热流 + 声明式玩法）
├── leaf-api/                     # Leaf/Paper 26.2 API 补丁模块（0024-LengPer-Rebrand-and-Mio-API.patch）
├── leaf-server/                  # Leaf/Paper 26.2 服务端模块
│   ├── src/main/java/org/lengper/server/          # LengPer 宿主、Chunk PDC 持久化、虚拟数据包挂载、机器 GUI、强制客户端握手、/mio 指令
│   ├── src/main/java/org/dreeam/leaf/config/modules/misc/LengPerMioConfig.java
│   └── paper-patches/features/0071-LengPer-Rebrand-and-Mio-Engine.patch
├── examples/
│   ├── mio-example-arcanetech/   # 官方示例澪式插件（含 assets/ 贴图与模型、data/ 虚拟数据包、HUD/按键/物理预测、@MioMixin 与机器 GUI）
│   └── bukkit-mio-bridge-demo/   # 官方示例 Bukkit/Paper 26.2 互通插件（调用 Mio 物品、事件与服务）
├── scripts/
│   ├── build-lengper.sh          # Linux / macOS 一键构建脚本
│   └── build-lengper.ps1         # Windows PowerShell 一键构建脚本
├── .github/workflows/
│   └── build-lengper.yml         # GitHub Actions 自动化构建与测试流水线
└── docs/
    ├── MIO_ARCHITECTURE.md       # 自研澪式插件引擎架构深度解析
    ├── MIO_PLUGIN_DEV_GUIDE.md   # 澪式插件 & Bukkit 混合开发实战指南
    └── LENGPER_CLIENT_GUIDE.md   # LengPer 26.2 纯自研多核专属客户端架构与接入指南
```

---

## 快速构建指南

### 环境要求
- **JDK 25**（推荐 Eclipse Temurin 25 / Azul Zulu 25）
- **Git**（Paperweight 2.0 补丁管线要求存在 `.git` 目录）
- **内存建议**：
  - 仅编译与测试 `lengper-mio-api` / `lengper-mio-runtime` / 示例 `.mio.jar`：`>= 2 GB`
  - 构建完整 Minecraft 26.2 服务端核心（`applyAllPatches` + `createLeafclipJar`）：`>= 8 GB`

### 一键构建命令

```bash
# Linux / macOS
chmod +x scripts/build-lengper.sh

# 1) 仅编译并测试自研澪式插件引擎（快速验证）
./scripts/build-lengper.sh mio

# 2) 全量构建：引擎测试 + 应用 Paper/Leaf/LengPer 26.2 补丁 + 打包 dist/lengper-26.2.jar + 示例插件
./scripts/build-lengper.sh all
```

```powershell
# Windows PowerShell
.\scripts\build-lengper.ps1 -Mode all
```

构建完成后产出：
- `dist/lengper-26.2.jar` — LengPer 26.2 可执行服务端核心
- `dist/lengper-agent-all.jar` — 服务端 Pre-Main JVM Agent（启动命令添加 `-javaagent:lengper-agent-all.jar` 开启 `net.minecraft.*` 级字节码织入）
- `dist/lengper-client-all.jar` — **LengPer 26.2 纯自研多核专属客户端核心**（原版 MC 26.2 客户端 JVM 参数添加 `-javaagent:lengper-client-all.jar` 即可进服自动接收插件内容并开启多核并行管线）
- `dist/mio-plugins/arcanetech-1.0.0.mio.jar` — 示例澪式插件（放入服务端 `mio-plugins/` 目录）
- `dist/plugins/bukkit-mio-bridge-demo-1.0.0.jar` — 示例 Bukkit 互通插件（放入服务端 `plugins/` 目录）

### 启动命令

```bash
# 常规启动（支持虚拟数据包、Chunk PDC 持久化、Capability、GUI、热重载及所有插件能力）
java -Xms2G -Xmx4G -jar dist/lengper-26.2.jar nogui

# 完整 ModLoader 级启动（额外挂载 Pre-Main Agent，支持 .mio.aw AccessWidener 与 @MioMixin 织入 net.minecraft.*）
java -javaagent:dist/lengper-agent-all.jar -Xms2G -Xmx4G -jar dist/lengper-26.2.jar nogui
```

---

## 服务端配置与管理指令

### 配置文件（`config/leaf-global.yml`）
LengPer 自动集成至 Leaf 全局配置模块的 `misc.lengper-mio` 节点：

```yaml
misc:
  lengper-mio:
    enabled: true
    plugins-directory: "mio-plugins"
    strict-mc-version-check: true
    bytecode-transform-enabled: true
    allow-core-package-transform: false
    bukkit-interop-enabled: true
    mod-protocol-bridge-enabled: true
    hot-reload-enabled: true
    debug-logging: false
```

### 管理员命令（`/lengper` 或别名 `/mio`，权限 `lengper.command.admin`）

| 命令 | 说明 |
| :--- | :--- |
| `/mio list` | 查看所有已加载的澪式插件及其运行阶段与状态 |
| `/mio info <pluginId>` | 查看指定澪式插件的清单、导出包、字节码转换器与耗时 |
| `/mio registry [items\|blocks\|entities\|recipes\|channels\|transformers]` | 检视自研注册表与 ASM 转换器审计记录 |
| `/mio give <玩家> <namespace:item> [数量]` | 发放指定澪式自定义物品（例如 `/mio give Steve arcanetech:aether_blade 1`） |
| `/mio reload [pluginId]` | 热重载单个或全部支持热重载的澪式插件 |
| `/mio enable\|disable <pluginId>` | 运行时动态启停指定澪式插件 |
| `/mio interop` | 输出 **Bukkit 插件 + 澪式插件 + 模组协议** 并和运行诊断报告 |
| `/mio version` | 查看 LengPer 26.2 核心与澪式引擎版本 |

---
## 特别鸣谢
### 江川服
因机械服的灵感诞生了服务端核心
### 梦想小屋
不知道怎么说鸣谢呢emm就算梦想小屋的第二个服务端核心的诞生吧...
### PaPer团队
感谢Paper官方团队提供LeafMC源码才得以改造诞生
### 八蓝米以勒(QQ：2671863036)，雨後黃昏(QQ：1308873925)
感谢八蓝米以勒，雨後黃昏因支持，鼓励诞生服务端核心
### [吉祥物]kjn
算是人杂闲等，也算吉祥物


## 文档导航
- [自研澪式插件引擎架构文档 (`docs/MIO_ARCHITECTURE.md`)](docs/MIO_ARCHITECTURE.md)
- [澪式插件开发与 Bukkit 互通指南 (`docs/MIO_PLUGIN_DEV_GUIDE.md`)](docs/MIO_PLUGIN_DEV_GUIDE.md)
