#!/usr/bin/env bash
# LengPer 1.21.10 版本核心 —— Paper 底座（Leaf 无该版本，按规则用 Paper）
set -euo pipefail
V="1.21.10"
echo ">>> 下载 Paper ${V}（底座：Paper，Leaf 无此版本）..."
API="https://api.papermc.io/v2/projects/paper/versions/${V}/builds"
BUILD=$(curl -s "$API" | python3 -c "import sys,json; print(json.load(sys.stdin)['builds'][-1]['build'])" 2>/dev/null || true)
if [ -z "$BUILD" ]; then
  echo "Paper 暂无 ${V} 构建——手动查看：https://papermc.io/downloads/paper"
  exit 1
fi
curl -fL -o paper.jar "${API}/${BUILD}/downloads/paper-${V}-${BUILD}.jar"
echo "✓ paper.jar 就绪（build ${BUILD}）：java -Xms1G -Xmx2G -jar paper.jar nogui"
