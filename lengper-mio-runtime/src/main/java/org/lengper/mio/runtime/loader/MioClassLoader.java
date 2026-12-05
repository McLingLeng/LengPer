package org.lengper.mio.runtime.loader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 自研澪式插件隔离混合类加载器：
 * <ol>
 *   <li>核心 API、JDK、Bukkit/Paper/Minecraft 包走父委派（确保类型唯一性）；</li>
 *   <li>插件自身 JAR 内的类优先本地加载，并在 {@code defineClass} 前经过自研 ASM 字节码转换管线；</li>
 *   <li>未命中时按拓扑查询其他澪式插件的 {@code exports} 导出包；</li>
 *   <li>最后回退到宿主（传统 Bukkit/Paper 插件与服务端）类加载器，实现模组式扩展与传统插件完全并存互通。</li>
 * </ol>
 */
public final class MioClassLoader extends URLClassLoader {

    private static final List<String> PARENT_FIRST_PREFIXES = List.of(
        "java.",
        "javax.",
        "jdk.",
        "sun.",
        "com.sun.",
        "org.slf4j.",
        "org.apache.logging.",
        "org.lengper.mio.api.",
        "org.bukkit.",
        "io.papermc.",
        "net.minecraft.",
        "net.kyori.",
        "com.mojang.",
        "org.dreeam.leaf.",
        "org.leavesmc."
    );

    static {
        registerAsParallelCapable();
    }

    private final String pluginId;
    private final Path jarPath;
    private final JarFile jarFile;
    private final MioClassLoaderGraph graph;

    public MioClassLoader(
        final String pluginId,
        final Path jarPath,
        final ClassLoader parent,
        final MioClassLoaderGraph graph
    ) throws IOException {
        super("MioClassLoader-" + pluginId, new URL[]{jarPath.toUri().toURL()}, parent);
        this.pluginId = pluginId;
        this.jarPath = jarPath;
        this.jarFile = new JarFile(jarPath.toFile());
        this.graph = graph;
    }

    public String pluginId() {
        return this.pluginId;
    }

    public Path jarPath() {
        return this.jarPath;
    }

    @Override
    protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                if (resolve) resolveClass(loaded);
                return loaded;
            }

            if (isParentFirst(name)) {
                try {
                    loaded = getParent().loadClass(name);
                    if (resolve) resolveClass(loaded);
                    return loaded;
                } catch (ClassNotFoundException ignored) {
                    // fall through to local/exported resolution
                }
            }

            // 1. Try local JAR (with bytecode transformation)
            try {
                loaded = findLocalClassInternal(name);
                if (resolve) resolveClass(loaded);
                return loaded;
            } catch (ClassNotFoundException ignored) {
                // continue
            }

            // 2. Try exported packages from other Mio plugins
            loaded = this.graph.findExportedClass(this.pluginId, name);
            if (loaded != null) {
                if (resolve) resolveClass(loaded);
                return loaded;
            }

            // 3. Try parent classloader
            try {
                loaded = getParent().loadClass(name);
                if (resolve) resolveClass(loaded);
                return loaded;
            } catch (ClassNotFoundException ignored) {
                // continue
            }

            // 4. Try host (Bukkit/Paper plugin shared classes)
            loaded = this.graph.findHostSharedClass(name);
            if (loaded != null) {
                if (resolve) resolveClass(loaded);
                return loaded;
            }

            throw new ClassNotFoundException(name);
        }
    }

    /**
     * 仅供类加载图跨插件解析导出包时调用，避免回环委派。
     */
    Class<?> loadLocalClass(final String name) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            final Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                return loaded;
            }
            return findLocalClassInternal(name);
        }
    }

    private Class<?> findLocalClassInternal(final String name) throws ClassNotFoundException {
        final String entryName = name.replace('.', '/') + ".class";
        final JarEntry entry = this.jarFile.getJarEntry(entryName);
        if (entry == null) {
            throw new ClassNotFoundException(name);
        }
        try (InputStream in = this.jarFile.getInputStream(entry)) {
            final byte[] rawBytes = in.readAllBytes();
            final byte[] finalBytes = this.graph.transformers().applyTransformers(name, rawBytes, this);
            definePackageIfNeeded(name);
            return defineClass(name, finalBytes, 0, finalBytes.length);
        } catch (IOException e) {
            throw new ClassNotFoundException("Failed to read class " + name + " from " + this.jarPath, e);
        }
    }

    private void definePackageIfNeeded(final String className) {
        final int dot = className.lastIndexOf('.');
        if (dot > 0) {
            final String pkgName = className.substring(0, dot);
            if (getDefinedPackage(pkgName) == null) {
                try {
                    definePackage(pkgName, null, null, null, null, null, null, null);
                } catch (IllegalArgumentException ignored) {
                    // concurrently defined
                }
            }
        }
    }

    private static boolean isParentFirst(final String name) {
        for (final String prefix : PARENT_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void close() throws IOException {
        try {
            this.jarFile.close();
        } finally {
            super.close();
        }
    }
}
