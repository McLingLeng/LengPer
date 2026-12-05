package org.lengper.mio.api;

import java.util.List;
import java.util.Map;

/**
 * 澪式插件重载结果摘要。
 */
public record MioReloadResult(
    List<String> reloadedPlugins,
    List<String> skippedPlugins,
    Map<String, String> failedPlugins,
    long durationMs
) {
    public MioReloadResult {
        reloadedPlugins = List.copyOf(reloadedPlugins);
        skippedPlugins = List.copyOf(skippedPlugins);
        failedPlugins = Map.copyOf(failedPlugins);
    }

    public boolean isSuccess() {
        return failedPlugins.isEmpty();
    }
}
