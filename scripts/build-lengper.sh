#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# LengPer 26.2 Server Core 一键构建脚本 (Linux / macOS)
# 基于 Winds-Studio/Leaf (ver/26.2) + 自研「澪式插件」(Mio Plugin) 引擎
# 环境要求: JDK 25+, Git, 建议 >= 8GB 可用内存（执行 Paperweight 全量构建时）
# ==============================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

MODE="${1:-all}" # mio | server | examples | all

echo "============================================================"
echo "  LengPer Server Core Builder (Pinned Minecraft 26.2)"
echo "  Mode: $MODE"
echo "============================================================"

if ! command -v java >/dev/null 2>&1; then
  echo "[ERROR] 未检测到 java 命令，请安装 JDK 25。" >&2
  exit 1
fi

JAVA_VER="$(java -version 2>&1 | head -n 1)"
echo "[INFO] Detected Java: $JAVA_VER"

if [ ! -d ".git" ]; then
  echo "[INFO] 初始化 Git 仓库（Paperweight 2.0 补丁管线要求存在 .git）..."
  git init
  git add -A
  git commit -m "LengPer 26.2 initial commit"
fi

build_mio() {
  echo "[STEP] 编译并运行自研澪式插件引擎与专属客户端 (:lengper-mio-api + :lengper-agent + :lengper-mio-runtime + :lengper-client)..."
  ./gradlew :lengper-mio-api:build :lengper-agent:fatAgentJar :lengper-mio-runtime:build :lengper-client:fatClientAgentJar :lengper-client:test --stacktrace --no-daemon
  mkdir -p "$ROOT_DIR/dist"
  AGENT_JAR="$(ls -t "$ROOT_DIR"/lengper-agent/build/libs/lengper-agent*-all.jar 2>/dev/null | head -n 1 || true)"
  if [ -n "$AGENT_JAR" ]; then
    cp "$AGENT_JAR" "$ROOT_DIR/dist/lengper-agent-all.jar"
    echo "[SUCCESS] 服务端 Pre-Main Agent 已输出至: $ROOT_DIR/dist/lengper-agent-all.jar"
  fi
  CLIENT_JAR="$(ls -t "$ROOT_DIR"/lengper-client/build/libs/lengper-client*-all.jar 2>/dev/null | head -n 1 || true)"
  if [ -n "$CLIENT_JAR" ]; then
    cp "$CLIENT_JAR" "$ROOT_DIR/dist/lengper-client-all.jar"
    echo "[SUCCESS] LengPer 26.2 专属客户端核心 Agent 已输出至: $ROOT_DIR/dist/lengper-client-all.jar"
  fi
}

build_server() {
  echo "[STEP] 应用 Paper 26.2 + Leaf 26.2 + LengPer 26.2 全量补丁..."
  ./gradlew applyAllPatches --stacktrace --no-daemon

  echo "[STEP] 构建 LengPer 26.2 可执行服务端核心 (Leafclip / Paperclip JAR)..."
  ./gradlew createPaperclipJar --stacktrace --no-daemon

  mkdir -p "$ROOT_DIR/dist"
  LATEST_JAR="$(find "$ROOT_DIR/leaf-server/build" -name '*.jar' \( -name '*paperclip*.jar' -o -name '*leafclip*.jar' -o -name '*bundler*.jar' \) -printf '%T@ %p\n' 2>/dev/null | sort -rn | head -n 1 | cut -d' ' -f2-)"
  if [ -n "$LATEST_JAR" ]; then
    OUT_JAR="$ROOT_DIR/dist/lengper-26.2.jar"
    cp "$LATEST_JAR" "$OUT_JAR"
    echo "[SUCCESS] LengPer 26.2 服务端核心已输出至: $OUT_JAR"
  else
    echo "[WARN] 未在 leaf-server/build 下找到 paperclip/leafclip/bundler jar，请检查 Gradle 输出。"
  fi
}

build_examples() {
  echo "[STEP] 构建示例澪式插件 (arcanetech.mio.jar)..."
  (cd "$ROOT_DIR/examples/mio-example-arcanetech" && ../../gradlew build --no-daemon)
  mkdir -p "$ROOT_DIR/dist/mio-plugins"
  cp "$ROOT_DIR"/examples/mio-example-arcanetech/build/libs/*.mio.jar "$ROOT_DIR/dist/mio-plugins/"

  if ls "$ROOT_DIR"/leaf-api/build/libs/leaf-api-*.jar >/dev/null 2>&1; then
    echo "[STEP] 构建示例 Bukkit<->Mio 互通插件 (bukkit-mio-bridge-demo.jar)..."
    (cd "$ROOT_DIR/examples/bukkit-mio-bridge-demo" && ../../gradlew build --no-daemon)
    mkdir -p "$ROOT_DIR/dist/plugins"
    cp "$ROOT_DIR"/examples/bukkit-mio-bridge-demo/build/libs/*.jar "$ROOT_DIR/dist/plugins/"
  else
    echo "[INFO] 跳过 bukkit-mio-bridge-demo（需先执行 server 构建生成 leaf-api JAR）。"
  fi
}

case "$MODE" in
  mio)
    build_mio
    ;;
  server)
    build_mio
    build_server
    ;;
  examples)
    build_mio
    build_examples
    ;;
  all)
    build_mio
    build_server
    build_examples
    ;;
  *)
    echo "用法: $0 [mio|server|examples|all]" >&2
    exit 1
    ;;
esac

echo "[DONE] LengPer 26.2 构建流程完成！"
