package org.lengper.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lengper.mio.api.MioVersionGuard;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * LengPer 26.2 Pre-Main JVM 字节码注入代理入口。
 * <p>
 * 启动参数：{@code java -javaagent:lengper-agent.jar -jar lengper-26.2.jar}
 * <br>可选参数：{@code -javaagent:lengper-agent.jar=pluginsDir=mio-plugins}
 */
public final class LengPerAgent {

    private LengPerAgent() {
    }

    public static void premain(final String agentArgs, final Instrumentation inst) {
        initialize(agentArgs, inst, "premain");
    }

    public static void agentmain(final String agentArgs, final Instrumentation inst) {
        initialize(agentArgs, inst, "agentmain");
    }

    private static void initialize(final String agentArgs, final Instrumentation inst, final String mode) {
        final Path pluginsDir = resolvePluginsDir(agentArgs);
        final MioAccessWidener accessWidener = new MioAccessWidener();
        final MioMixinWeaver mixinWeaver = new MioMixinWeaver();
        int scannedJars = 0;

        if (Files.isDirectory(pluginsDir)) {
            final List<Path> jars = new ArrayList<>();
            try (Stream<Path> stream = Files.list(pluginsDir)) {
                stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        final String n = p.getFileName().toString().toLowerCase();
                        return n.endsWith(".mio.jar") || n.endsWith(".jar");
                    })
                    .sorted()
                    .forEach(jars::add);
            } catch (Exception e) {
                System.err.println("[LengPer-Agent] Failed to list plugins directory " + pluginsDir + ": " + e);
            }

            for (final Path jarPath : jars) {
                if (scanPluginJar(jarPath, accessWidener, mixinWeaver)) {
                    scannedJars++;
                }
            }
        }

        final LengPerPreMainTransformer transformer = new LengPerPreMainTransformer(accessWidener, mixinWeaver);
        inst.addTransformer(transformer, true);
        LengPerAgentBridge.markAttached(inst, accessWidener.ruleCount(), mixinWeaver.ruleCount(), 0);

        System.out.println("[LengPer-Agent] Attached via " + mode + " (Pinned MC " + MioVersionGuard.PINNED_MC_VERSION
            + ") | scanned=" + scannedJars + " mio jars, accessWideners=" + accessWidener.ruleCount()
            + ", mixinWeaves=" + mixinWeaver.ruleCount() + " (dir=" + pluginsDir.toAbsolutePath() + ")");
    }

    private static boolean scanPluginJar(
        final Path jarPath,
        final MioAccessWidener accessWidener,
        final MioMixinWeaver mixinWeaver
    ) {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            final JarEntry manifestEntry = jar.getJarEntry("mio.json");
            if (manifestEntry == null) {
                return false;
            }
            final JsonObject root;
            try (InputStream in = jar.getInputStream(manifestEntry);
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                root = JsonParser.parseReader(reader).getAsJsonObject();
            }

            final String pluginId = root.has("id") ? root.get("id").getAsString().trim() : jarPath.getFileName().toString();
            final String mcVersion = root.has("mcVersion")
                ? root.get("mcVersion").getAsString().trim()
                : MioVersionGuard.PINNED_MC_VERSION;
            if (!MioVersionGuard.isCompatibleMinecraftVersion(mcVersion)) {
                System.err.println("[LengPer-Agent] Skipping incompatible Mio plugin '" + pluginId
                    + "' (mcVersion=" + mcVersion + ", pinned=" + MioVersionGuard.PINNED_MC_VERSION + ")");
                return false;
            }

            // 1. Parse declared .mio.aw AccessWidener files
            if (root.has("accessWideners") && root.get("accessWideners").isJsonArray()) {
                final JsonArray arr = root.getAsJsonArray("accessWideners");
                for (final JsonElement elem : arr) {
                    final String awPath = elem.getAsString().trim();
                    final JarEntry awEntry = jar.getJarEntry(awPath);
                    if (awEntry == null) {
                        System.err.println("[LengPer-Agent] Missing AccessWidener '" + awPath + "' in " + jarPath.getFileName());
                        continue;
                    }
                    try (InputStream awIn = jar.getInputStream(awEntry)) {
                        accessWidener.parse(pluginId, new String(awIn.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }

            // 2. Scan declared @MioMixin classes using zero-classloading ASM reader
            if (root.has("mixins") && root.get("mixins").isJsonArray()) {
                final JsonArray arr = root.getAsJsonArray("mixins");
                for (final JsonElement elem : arr) {
                    final String mixinClass = elem.getAsString().trim();
                    final String entryName = mixinClass.replace('.', '/') + ".class";
                    final JarEntry classEntry = jar.getJarEntry(entryName);
                    if (classEntry == null) {
                        System.err.println("[LengPer-Agent] Missing @MioMixin class '" + mixinClass + "' in " + jarPath.getFileName());
                        continue;
                    }
                    try (InputStream cIn = jar.getInputStream(classEntry)) {
                        final MioMixinScanner.ScanResult scan = MioMixinScanner.scanClassBytes(pluginId, jarPath, cIn.readAllBytes());
                        for (final MioAccessWidener.Rule r : scan.accessorWideners()) {
                            accessWidener.addRule(r);
                        }
                        for (final MioMixinScanner.InjectRule inject : scan.injects()) {
                            mixinWeaver.addInject(inject);
                        }
                        for (final MioMixinScanner.RedirectRule redirect : scan.redirects()) {
                            mixinWeaver.addRedirect(redirect);
                        }
                    }
                }
            }
            return true;
        } catch (Throwable t) {
            System.err.println("[LengPer-Agent] Failed to scan " + jarPath.getFileName() + ": " + t);
            return false;
        }
    }

    private static Path resolvePluginsDir(final String agentArgs) {
        if (agentArgs != null && !agentArgs.isBlank()) {
            for (final String part : agentArgs.split(",")) {
                final String trimmed = part.trim();
                if (trimmed.startsWith("pluginsDir=")) {
                    return Path.of(trimmed.substring("pluginsDir=".length()).trim());
                }
            }
        }
        final String sysProp = System.getProperty("lengper.mio.pluginsDir");
        if (sysProp != null && !sysProp.isBlank()) {
            return Path.of(sysProp.trim());
        }
        return Path.of("mio-plugins");
    }
}
