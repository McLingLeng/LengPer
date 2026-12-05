# LengPer 26.2 澪式插件（Mio Plugin）开发与 Bukkit 互通指南

本指南带你从零开发一个面向 **LengPer 26.2**（Minecraft `26.2` / Java 25）的自研 **澪式插件（`.mio.jar`）**，并演示如何让传统 **Bukkit/Paper 26.2 插件** 与其双向无缝互通。

---

## 1. 准备工作

- JDK 25
- 依赖 `lengper-mio-api`（构建 LengPer 后位于 `lengper-mio-api/build/libs/`）
- 打包后缀建议为 `.mio.jar`（也兼容 `.jar`，但根目录下必须包含 `mio.json`）

---

## 2. 编写 `mio.json` 清单文件

将 `mio.json` 置于 `src/main/resources/mio.json`：

```json
{
  "id": "my_arcane_mod",
  "name": "My Arcane Mod",
  "version": "1.0.0",
  "mcVersion": "26.2",
  "apiVersion": "1.0.0",
  "entrypoint": "com.example.arcane.MyArcanePlugin",
  "description": "我的第一个 LengPer 26.2 澪式插件",
  "authors": ["YourName"],
  "dependencies": [
    { "id": "arcanetech", "version": ">=1.0.0", "target": "MIO", "optional": true },
    { "id": "Vault", "target": "BUKKIT", "optional": true }
  ],
  "exports": [
    "com.example.arcane.api"
  ],
  "transformers": [
    "com.example.arcane.MyAsmTransformer"
  ],
  "hotReloadable": true
}
```

### 字段说明
- `id`：全小写标识符，正则 `^[a-z][a-z0-9_-]{1,63}$`，同时作为默认命名空间。
- `mcVersion`：必须兼容 `26.2`（支持 `"26.2"`、`"26.2.x"`）。开启严格版本锁时，不匹配 `26.2` 的插件将被安全拒绝并在 `/mio list` 中标红诊断。
- `dependencies[].target`：支持 `MIO`（其他澪式插件）、`BUKKIT`（传统 Bukkit/Paper/Leaf 插件）与 `ANY`。
- `exports`：声明对外公开的 Java 包前缀，其他澪式插件只能加载这些导出包中的类。
- `transformers`：声明实现 `MioBytecodeTransformer` 的类全限定名，在 `PRE_BOOTSTRAP` 阶段自动装配。

---

## 3. 实现 `MioPlugin` 入口类

```java
package com.example.arcane;

import org.lengper.mio.api.*;
import org.lengper.mio.api.event.MioSubscribe;
import org.lengper.mio.api.event.builtin.MioPlayerJoinEvent;
import org.lengper.mio.api.registry.*;
import org.lengper.mio.api.service.MioServicePriority;

import java.util.List;
import java.util.Map;

public final class MyArcanePlugin implements MioPlugin {

    @Override
    public void onRegisterContent(final MioContentContext ctx) {
        final MioKey staffKey = ctx.key("star_staff");

        // 注册自定义物品
        ctx.registerItem(MioItemDefinition.builder(staffKey)
            .displayName("§e星辰法杖")
            .baseMaterial("BLAZE_ROD")
            .customModelData(262100)
            .lore("§7右键召唤星辰之力")
            .behavior(new MioItemBehavior() {
                @Override
                public boolean onUse(final MioItemContext itemCtx) {
                    itemCtx.player().sendActionBar("§e✦ 星辰法杖已激活！");
                    return true;
                }
            })
            .build());

        // 注册合成配方（直接接入 Minecraft 26.2 工作台）
        ctx.registerRecipe(MioRecipeDefinition.shaped(
            ctx.key("star_staff_recipe"),
            staffKey,
            1,
            List.of(" N ", " B ", " B "),
            Map.of(
                'N', MioKey.minecraft("nether_star"),
                'B', MioKey.minecraft("blaze_rod")
            )
        ));

        // 注册客户端模组通信通道
        ctx.registerChannel(ctx.key("sync"), packet ->
            packet.replyUtf8("ok:" + packet.payloadAsUtf8()));
    }

    @Override
    public void onEnable(final MioPluginContext ctx) {
        ctx.engine().getEventBus().registerListeners(ctx.container().id(), this);
        ctx.engine().getScheduler().runSyncTimer(ctx.container().id(), 20, 200, () ->
            ctx.logger().debug("StarStaff periodic sync tick"));
    }

    @MioSubscribe
    public void onJoin(final MioPlayerJoinEvent event) {
        event.player().sendMessage("§b欢迎体验 LengPer 26.2 澪式插件！");
    }
}
```

---

## 4. 在传统 Bukkit / Paper 26.2 插件中调用澪式生态

LengPer 26.2 在 `org.bukkit.Server` 与 `org.bukkit.Bukkit` 上直接暴露了 `Bukkit.getMioEngine()`，并自动双向同步服务总线与事件总线：

```java
// 1. 获取 LengPer 澪式引擎
MioEngine mio = Bukkit.getMioEngine();

// 2. 生成澪式插件注册的自定义物品为标准 Bukkit ItemStack
mio.getInterop().createNativeItemStack(MioKey.of("arcanetech", "aether_blade"), 1)
    .map(ItemStack.class::cast)
    .ifPresent(stack -> player.getInventory().addItem(stack));

// 3. 调用由澪式插件注册的跨生态服务（Bukkit ServicesManager 与 MioServiceBus 二者皆可）
ArcaneEnergyService energy = Bukkit.getServicesManager().load(ArcaneEnergyService.class);
if (energy != null) {
    energy.addPlayerMana(player.getUniqueId(), 100);
}

// 4. 在 Bukkit 插件中直接订阅澪式自定义事件
mio.getEventBus().subscribe("bukkit:MyShop", MioCustomItemUseEvent.class, evt -> {
    getLogger().info("玩家使用了澪式物品: " + evt.item().id());
});
```

---

## 5. 参考完整源码示例

仓库内已附带两套可直接参考/构建的完整示例工程：
- **示例澪式插件**：`examples/mio-example-arcanetech/`（完整涵盖物品、可 Tick 方块、实体、配方、附魔、数据组件、网络通道、ASM 9 转换器与导出服务）
- **示例 Bukkit 互通插件**：`examples/bukkit-mio-bridge-demo/`（完整演示标准 Paper 26.2 插件读取澪式服务、生成自定义物品与监听事件）
