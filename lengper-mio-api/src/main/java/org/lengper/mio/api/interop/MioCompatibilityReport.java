package org.lengper.mio.api.interop;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 运行时「传统插件 + 澪式插件 + 模组协议」并和运行兼容诊断报告。
 */
public record MioCompatibilityReport(
    String coreName,
    String minecraftVersion,
    Instant generatedAt,
    List<String> enabledMioPlugins,
    List<String> failedMioPlugins,
    Set<String> activeBukkitPlugins,
    Set<String> activeProtocolNamespaces,
    int registeredItems,
    int registeredBlocks,
    int registeredEntities,
    int registeredRecipes,
    int registeredChannels,
    int registeredTransformers,
    Map<String, Set<String>> transformerConflicts,
    List<String> warnings
) {
    public MioCompatibilityReport {
        enabledMioPlugins = List.copyOf(enabledMioPlugins);
        failedMioPlugins = List.copyOf(failedMioPlugins);
        activeBukkitPlugins = Set.copyOf(activeBukkitPlugins);
        activeProtocolNamespaces = Set.copyOf(activeProtocolNamespaces);
        transformerConflicts = Map.copyOf(transformerConflicts);
        warnings = List.copyOf(warnings);
    }
}
