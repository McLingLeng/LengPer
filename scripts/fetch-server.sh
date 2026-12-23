#!/usr/bin/env bash
# LengPer 1.21.11 版本核心 —— Leaf 底座（Leaf 支持该版本）
set -euo pipefail
V="1.21.11"
echo ">>> 下载 Leaf ${V}（底座：Leaf）..."
if curl -sfL -o leaf.jar "https://api.leafmc.io/v2/projects/leaf/versions/${V}/builds/latest/downloads/leaf-${V}-latest.jar"; then
  echo "✓ leaf.jar 就绪：java -Xms1G -Xmx2G -jar leaf.jar nogui"
else
  echo "Leaf API 未返回 ${V} 构建——手动下载：https://github.com/LeafMC/Leaf/releases"
  exit 1
fi
