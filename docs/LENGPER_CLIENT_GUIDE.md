# LengPer 26.2 纯自研专属客户端核心（`lengper-client`）架构与使用指南

> **设计目标**：玩家只需挂载一个轻量化、100% 自研的 `lengper-client-all.jar`（零 Fabric / NeoForge / Mixin 依赖），**进服瞬间自动流式接收服务端所有 LengPlugin / 澪式插件（`*.mio.jar`）的资产与声明式玩法**，并通过**多核并行渲染准备与资产烘焙管线**打破 Minecraft 客户端单核瓶颈。

---

## 1. 为什么传统客户端“进服卡、单核慢、整合包难维护”？

| 痛点 | 传统 Mod 客户端 | LengPer 26.2 专属客户端 (`lengper-client`) |
| :--- | :--- | :--- |
| **进服同步与换服** | 玩家必须提前下载几百 MB 整合包，换服需重启客户端 | **进服即热流同步**：基于 SHA-256 内容寻址（CAS）增量分片下发，二次进服/同生态群组换服 **0 字节秒命中**，换服自动重置零重启 |
| **安全性** | 客户端模组运行任意本地代码 | **声明式安全沙箱**：模型/贴图/音效 + 声明式 HUD / 自定义按键 / 物理预测 / 粒子特效，杜绝任意代码执行风险 |
| **客户端单核瓶颈** | 区块网格、视锥剔除、粒子步进、资源解压全部挤在单个 `Render thread` 上导致掉帧 | **三层异构多核架构**：`ForkJoinPool` 多核计算池 + Java 25 虚拟线程 IO 解压池 + `2.5ms` 帧预算无锁主线程提交队列 |

---

## 2. 进服动态内容热流协议（Server ⇄ Client）

LengPer 在服务端与客户端之间建立了 6 条轻量级自定义载荷通道（全部严格限制单帧 `<= 24 KiB`，匹配 Minecraft 26.2 32 KiB 载荷上限）：

```text
玩家连接 LengPer 26.2 服务器
   │
   ├─[1] 服务端 ──(lengper:handshake)──▶ 发送 Challenge (protocol=1, mc=26.2, sessionToken)
   │     客户端 ◀──(lengper:handshake)── 回报客户端版本、物理核数、多核工作线程数与校验 Token
   │     (若服务端开启 require-lengper-client: true 且 100 tick 内未通过鉴权，自动优雅断开提示)
   │
   ├─[2] 服务端 ──(lengper:asset_manifest)──▶ 下发完整 MioClientSyncBundle：
   │       • MioRegistrySnapshot（自定义物品/方块/实体/附魔/组件）
   │       • MioHudDefinition[]（声明式客户端 HUD 布局）
   │       • MioKeybindDefinition[]（声明式自定义按键绑定）
   │       • MioClientPredictionSpec[]（自定义挖掘硬度/武器冷却/移动预测）
   │       • MioAssetManifest（各插件 assets/ 的确定性 SHA-256 清单）
   │
   ├─[3] 客户端查询本地 CAS 缓存 (~/.lengper/cache/sha256/<xx>/<hash>.gzzip)
   │     客户端 ──(lengper:asset_chunk)──▶ 上报已拥有的 haveHashes 列表
   │
   ├─[4] 服务端使用 Java 25 虚拟线程异步切片流式补发仅缺失的 24 KiB 二进制分片
   │     服务端 ──(lengper:asset_chunk)──▶ [ASSET_CHUNK ...] + [STREAM_COMPLETE]
   │
   ├─[5] 客户端触发 ParallelAssetBakery 多核并发管线：
   │       GZIP 解压 → SHA-256 落盘 CAS → 多核并行解析 JSON 模型 & PNG 尺寸 → 合成虚拟 ResourcePack
   │       (全程在后台计算池完成，主渲染线程 0ms 卡顿)
   │
   └─[6] 游戏运行期低延迟互动：
         • 客户端按键触发 ──(lengper:keybind_trigger)──▶ 服务端回调插件技能逻辑
         • 服务端状态变化 ──(lengper:hud_delta)────────▶ 客户端 60+ FPS 实时更新 HUD 进度条与文本
         • 服务端特效指令 ──(lengper:fx_emit)──────────▶ 客户端多核粒子引擎并行模拟爆发特效
```

---

## 3. 如何打破 Minecraft 客户端单核限制？

OpenGL / LWJGL 渲染上下文要求最终的 GPU DrawCall 与 Buffer Upload 在主渲染线程执行，但实际上每帧消耗最多 CPU 时间的**视锥裁剪、脏区块网格顶点与 AO 烘焙、数万级粒子物理与实体插值、以及进服海量贴图/模型解码**全都可以完全脱离主线程！

LengPer 自研的 `org.lengper.client.multicore` 采用三层异构多核架构：

1. **Compute Pool（`LengPerClientScheduler` / `ForkJoinPool`）**：
   - 默认启用 `max(2, cores - 1)` 条名为 `LengPer-Compute-N` 的工作窃取线程（可通过 `-javaagent:lengper-client-all.jar=workers=8` 显式指定）。
   - 驱动 `ParallelFramePrepPipeline`：
     - **阶段 A — 多核 6 平面 AABB 视锥剔除（`CullTask`）**：将上万个区块段包围盒（扁平 SOA 数组，极度贴合 CPU L1 缓存）并行分片裁剪并计算到相机距离；
     - **阶段 B — 多核区块段网格顶点与 AO 并发构建（`MeshBuildTask`）**：所有可见脏区块段在多核同时构建只读 `BuiltSectionMesh` 顶点缓冲；
     - **阶段 C — 多核粒子/实体物理步进（`ParticleStepTask`）**：20,000+ 粒子零 GC 并行更新位置、速度与生命周期。
2. **IO / Streaming Pool（Java 25 Virtual Threads）**：
   - 进服资产分片重组、GZIP 解压、SHA-256 哈希核验与本地 CAS 原子落盘全部运行在虚拟线程，绝不抢占计算核或主渲染线程。
3. **主渲染线程帧预算提交队列（`drainMainThreadBudget(2_500_000 ns)`）**：
   - 每帧在 `LevelRenderer#renderLevel` 织入点按默认 `2.5ms` 预算批量消化多核计算结果上传 GPU，杜绝“一帧瞬间上传几十个区块导致画面卡顿 100ms”的 0.1% Low FPS 掉帧尖刺。

---

## 4. 客户端启动方式（零第三方 ModLoader 依赖）

构建完成后将产出 `dist/lengper-client-all.jar`。在任意标准 Minecraft `26.2` 启动器（HMCL / PCL2 / Prism Launcher / 官方启动器）的 **JVM 参数** 中添加一行即可：

```bash
# 自动根据本机 CPU 核心数配置多核工作线程，默认缓存位于 ~/.lengper/cache
-javaagent:/path/to/lengper-client-all.jar

# 或自定义多核线程数与本地资产缓存目录
-javaagent:/path/to/lengper-client-all.jar=workers=6,cacheDir=/data/lengper-cache
```

### 客户端 Pre-Main Agent 织入的 5 个原版挂接点
`LengPerClientBytecodeTransformer` 使用 ASM 9.10.1 在原版 Minecraft 26.2 客户端类加载前织入：
- `net.minecraft.client.renderer.LevelRenderer#renderLevel` → 每帧预算提交与多核帧前准备
- `net.minecraft.client.renderer.chunk.SectionRenderDispatcher#<init>` → 绑定 LengPer 多核区块网格拓扑
- `net.minecraft.client.gui.Gui#render` → 渲染服务端下发的声明式 HUD 覆盖层
- `net.minecraft.client.KeyboardHandler#keyPress` → 响应服务端下发的声明式自定义按键
- `net.minecraft.client.multiplayer.ClientPacketListener#close / onDisconnect` → 断线/切服自动重置所有虚拟资产与声明式玩法状态

---

## 5. 服务端对应配置与监控指令

在服务端 `config/leaf-global.yml` 中自动生成：

```yaml
misc:
  lengper-mio:
    client:
      require-lengper-client: true        # 纯自研专属客户端模式：强制校验 LengPer 26.2 客户端握手
      handshake-timeout-ticks: 100        # 握手超时（100 tick = 5 秒）
      kick-message: "§c本服务器运行于 LengPer 26.2，请使用 LengPer 26.2 专属客户端..."
```

管理员可在游戏内或控制台实时执行：
- `/mio clients` — 查看所有在线 LengPer 客户端版本、CPU 核数、多核工作线程数、CAS 缓存命中数与下发流量。
