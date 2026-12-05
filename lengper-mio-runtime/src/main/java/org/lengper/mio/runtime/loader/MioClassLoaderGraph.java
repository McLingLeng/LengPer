package org.lengper.mio.runtime.loader;

import org.lengper.mio.api.bytecode.MioTransformerRegistry;
import org.lengper.mio.runtime.MioServerHost;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 澪式插件类加载拓扑图：
 * 负责维护各澪式插件的导出包映射（{@code exports}），并在澪式插件之间、以及传统 Bukkit/Paper 插件与澪式插件之间安全桥接共享类。
 */
public final class MioClassLoaderGraph {

    private final Map<String, MioClassLoader> loadersByPlugin = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> exportsByPlugin = new ConcurrentHashMap<>();
    private final MioTransformerRegistry transformers;
    private final MioServerHost host;

    public MioClassLoaderGraph(final MioTransformerRegistry transformers, final MioServerHost host) {
        this.transformers = transformers;
        this.host = host;
    }

    public void register(final String pluginId, final MioClassLoader loader, final Set<String> exportedPackages) {
        this.loadersByPlugin.put(pluginId, loader);
        this.exportsByPlugin.put(pluginId, Set.copyOf(exportedPackages));
    }

    public void unregister(final String pluginId) {
        this.loadersByPlugin.remove(pluginId);
        this.exportsByPlugin.remove(pluginId);
    }

    public MioTransformerRegistry transformers() {
        return this.transformers;
    }

    /**
     * 在其他已注册澪式插件的导出包中查找类（跳过请求方自身，避免递归死循环）。
     */
    public Class<?> findExportedClass(final String requesterPluginId, final String className) {
        for (final Map.Entry<String, Set<String>> entry : this.exportsByPlugin.entrySet()) {
            final String providerId = entry.getKey();
            if (providerId.equals(requesterPluginId)) {
                continue;
            }
            if (isPackageExported(className, entry.getValue())) {
                final MioClassLoader loader = this.loadersByPlugin.get(providerId);
                if (loader != null) {
                    try {
                        return loader.loadLocalClass(className);
                    } catch (ClassNotFoundException ignored) {
                        // continue checking other providers
                    }
                }
            }
        }
        return null;
    }

    /**
     * 供 Bukkit/Paper 插件或互通桥解析共享类：优先查找澪式导出包，再回退宿主（Bukkit/Paper 插件及服务端类路径）。
     */
    public Optional<Class<?>> resolveSharedClass(final String className) {
        final Class<?> fromMio = findExportedClass("", className);
        if (fromMio != null) {
            return Optional.of(fromMio);
        }
        return this.host.resolveHostSharedClass(className);
    }

    public Class<?> findHostSharedClass(final String className) {
        return this.host.resolveHostSharedClass(className).orElse(null);
    }

    private static boolean isPackageExported(final String className, final Set<String> exports) {
        for (final String pkg : exports) {
            if ("*".equals(pkg)) {
                return true;
            }
            final String normalized = pkg.endsWith(".") ? pkg : pkg + ".";
            if (className.startsWith(normalized) || className.equals(pkg)) {
                return true;
            }
        }
        return false;
    }
}
