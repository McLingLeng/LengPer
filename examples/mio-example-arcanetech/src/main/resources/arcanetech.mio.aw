# LengPer Mio AccessWidener v1
# 在类加载前（Pre-Main JVM Agent）拓宽目标类/方法/字段的访问级别
mioAccessWidener v1

# 示例：允许插件直接访问 MinecraftServer 的 tickCount 字段（仅在挂载 -javaagent:lengper-agent-all.jar 时生效）
accessible field net/minecraft/server/MinecraftServer tickCount I
