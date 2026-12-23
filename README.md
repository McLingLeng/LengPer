# LengPer 版本核心 —— Minecraft 1.21.11

> **一版一分支**：本分支即 Minecraft **1.21.11** 的版本核心。
> 仓库规则：一个分支代表一个版本。

## 底座

**Leaf**（Leaf 支持 1.21.11 —— 分支附带 `leaf-archived-patches/removed/1.21.11` 真实补丁数据）

判定规则（全仓库统一）：**Leaf 有该版本 → Leaf 底座；Leaf 没有 → Paper 底座**。

## 快速开始

```bash
bash scripts/fetch-server.sh  # → leaf.jar
java -Xms1G -Xmx2G -jar <底座>.jar nogui
```

## 相关分支

| 分支 | 内容 |
|---|---|
| `main` | **26.2 版本核心**（仓库主分支，原 LengPer 26.2 完整工程：leaf-server + lengper-mio + agent）|
| `LengPer` | **DualCore 模组加载器**（Fabric + Forge + NeoForge + LengPer-Mio 四大兼容，一次构建 26 版本 jar）|
| `ver/1.21.11` | 本分支：**1.21.11 版本核心**（Leaf 底座）|
