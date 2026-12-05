# ==============================================================================
# LengPer 26.2 Server Core 一键构建脚本 (Windows PowerShell)
# 基于 Winds-Studio/Leaf (ver/26.2) + 自研「澪式插件」(Mio Plugin) 引擎
# ==============================================================================
param(
    [ValidateSet("mio", "server", "examples", "all")]
    [string]$Mode = "all"
)

$ErrorActionPreference = "Stop"
$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $RootDir

Write-Host "============================================================" -ForegroundColor Cyan
Write-Host "  LengPer Server Core Builder (Pinned Minecraft 26.2)" -ForegroundColor Cyan
Write-Host "  Mode: $Mode" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw "未检测到 java 命令，请先安装 JDK 25 并配置 PATH。"
}

if (-not (Test-Path ".git")) {
    Write-Host "[INFO] 初始化 Git 仓库以满足 Paperweight 2.0 要求..."
    git init
    git add -A
    git commit -m "LengPer 26.2 initial commit"
}

function Build-Mio {
    Write-Host "[STEP] 编译并测试自研澪式插件引擎与专属客户端 (:lengper-mio-api + :lengper-agent + :lengper-mio-runtime + :lengper-client)..." -ForegroundColor Green
    .\gradlew.bat :lengper-mio-api:build :lengper-agent:fatAgentJar :lengper-mio-runtime:build :lengper-client:fatClientAgentJar :lengper-client:test --stacktrace --no-daemon
    New-Item -ItemType Directory -Force -Path "$RootDir\dist" | Out-Null
    $agentJar = Get-ChildItem "$RootDir\lengper-agent\build\libs\lengper-agent*-all.jar" -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($agentJar) {
        Copy-Item $agentJar.FullName "$RootDir\dist\lengper-agent-all.jar" -Force
        Write-Host "[SUCCESS] 服务端 Pre-Main Agent 已输出至: $RootDir\dist\lengper-agent-all.jar" -ForegroundColor Cyan
    }
    $clientJar = Get-ChildItem "$RootDir\lengper-client\build\libs\lengper-client*-all.jar" -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($clientJar) {
        Copy-Item $clientJar.FullName "$RootDir\dist\lengper-client-all.jar" -Force
        Write-Host "[SUCCESS] LengPer 26.2 专属客户端核心 Agent 已输出至: $RootDir\dist\lengper-client-all.jar" -ForegroundColor Cyan
    }
}

function Build-Server {
    Write-Host "[STEP] 应用 Paper 26.2 + Leaf 26.2 + LengPer 26.2 补丁..." -ForegroundColor Green
    .\gradlew.bat applyAllPatches --stacktrace --no-daemon

    Write-Host "[STEP] 构建 LengPer 26.2 服务端核心 JAR..." -ForegroundColor Green
    .\gradlew.bat createLeafclipJar --stacktrace --no-daemon

    New-Item -ItemType Directory -Force -Path "$RootDir\dist" | Out-Null
    $jar = Get-ChildItem "$RootDir\leaf-server\build\libs\*leafclip*.jar" -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($jar) {
        $outJar = "$RootDir\dist\lengper-26.2.jar"
        Copy-Item $jar.FullName $outJar -Force
        Write-Host "[SUCCESS] LengPer 26.2 服务端核心已输出至: $outJar" -ForegroundColor Cyan
    }
}

function Build-Examples {
    Write-Host "[STEP] 构建示例澪式插件 (arcanetech.mio.jar)..." -ForegroundColor Green
    Push-Location "$RootDir\examples\mio-example-arcanetech"
    ..\..\gradlew.bat build --no-daemon
    Pop-Location
    New-Item -ItemType Directory -Force -Path "$RootDir\dist\mio-plugins" | Out-Null
    Copy-Item "$RootDir\examples\mio-example-arcanetech\build\libs\*.mio.jar" "$RootDir\dist\mio-plugins\" -Force

    if (Test-Path "$RootDir\leaf-api\build\libs\leaf-api-*.jar") {
        Write-Host "[STEP] 构建示例 Bukkit<->Mio 互通插件..." -ForegroundColor Green
        Push-Location "$RootDir\examples\bukkit-mio-bridge-demo"
        ..\..\gradlew.bat build --no-daemon
        Pop-Location
        New-Item -ItemType Directory -Force -Path "$RootDir\dist\plugins" | Out-Null
        Copy-Item "$RootDir\examples\bukkit-mio-bridge-demo\build\libs\*.jar" "$RootDir\dist\plugins\" -Force
    }
}

switch ($Mode) {
    "mio"      { Build-Mio }
    "server"   { Build-Mio; Build-Server }
    "examples" { Build-Mio; Build-Examples }
    "all"      { Build-Mio; Build-Server; Build-Examples }
}

Write-Host "[DONE] LengPer 26.2 构建流程完成！" -ForegroundColor Cyan
