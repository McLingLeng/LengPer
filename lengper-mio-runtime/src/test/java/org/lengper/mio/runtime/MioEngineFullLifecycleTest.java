package org.lengper.mio.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioPluginState;
import org.lengper.mio.api.MioReloadResult;
import org.lengper.mio.api.event.CancellableMioEvent;
import org.lengper.mio.api.event.MioEventPriority;
import org.lengper.mio.api.interop.MioCompatibilityReport;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.api.registry.MioRecipeDefinition;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class MioEngineFullLifecycleTest {

    public static final class SampleEvent extends CancellableMioEvent {
        public final List<String> trace = new ArrayList<>();
    }

    @Test
    void fullEndToEndMioPluginJarLoadingAsmTransformRegistriesAndHotReload(@TempDir final Path tempDir) throws Exception {
        final Path pluginsDir = tempDir.resolve("mio-plugins");
        Files.createDirectories(pluginsDir);

        // 1. Build real .mio.jar #1: core_test (exports pkg, registers ASM transformer + item/block/entity/recipe/channel/service)
        buildCorePluginJar(tempDir.resolve("build-core"), pluginsDir.resolve("core-test.mio.jar"));

        // 2. Build real .mio.jar #2: addon_test (depends on core_test & Bukkit Vault, tests exported shared API & isolation)
        buildAddonPluginJar(tempDir.resolve("build-addon"), pluginsDir.resolve("addon-test.mio.jar"),
            pluginsDir.resolve("core-test.mio.jar"));

        // 3. Build an incompatible MC 1.21.4 plugin to verify strict 26.2 version lock rejects it cleanly
        buildIncompatibleJar(pluginsDir.resolve("old-mc.mio.jar"));

        final List<String> sentPayloads = new CopyOnWriteArrayList<>();
        final List<MioKey> registeredRecipes = new CopyOnWriteArrayList<>();
        final MioServerHost testHost = new MioServerHost() {
            @Override
            public boolean isBukkitPluginPresent(final String pluginName) {
                return "Vault".equals(pluginName);
            }

            @Override
            public Set<String> getBukkitPluginNames() {
                return Set.of("Vault", "ProtocolLib");
            }

            @Override
            public Set<String> getActiveModProtocolNamespaces() {
                return Set.of("lengper", "leaves", "core_test");
            }

            @Override
            public void onRecipeRegistered(final String ownerPluginId, final MioRecipeDefinition recipe) {
                registeredRecipes.add(recipe.id());
            }

            @Override
            public void sendCustomPayload(final MioPlayerRef player, final MioKey channelId, final byte[] payload) {
                sentPayloads.add(channelId.asString() + ":" + new String(payload, StandardCharsets.UTF_8));
            }
        };

        final MioRuntimeConfig config = new MioRuntimeConfig(
            pluginsDir, true, false, true, true, true, true, true
        );
        final LengPerMioEngine engine = new LengPerMioEngine(config, testHost, getClass().getClassLoader());

        // Execute full LengPer 26.2 lifecycle
        engine.preBootstrap();
        engine.bootstrap();
        engine.registerContent();
        engine.commonSetup();
        engine.enableAll();
        engine.serverStarted();

        // Strict MC 26.2 guard marked old-mc.mio.jar as FAILED (for diagnostics) without blocking valid plugins
        assertEquals(MioPluginState.FAILED, engine.getPlugin("old_mc").orElseThrow().state());
        assertTrue(engine.getPlugin("old_mc").orElseThrow().failureCause().isPresent());
        assertEquals(3, engine.getPlugins().size());
        assertEquals(MioPluginState.ENABLED, engine.getPlugin("core_test").orElseThrow().state());
        assertEquals(MioPluginState.ENABLED, engine.getPlugin("addon_test").orElseThrow().state());

        // Verify content registries
        assertTrue(engine.getRegistries().items().contains(MioKey.of("core_test", "ether_wand")));
        assertTrue(engine.getRegistries().blocks().contains(MioKey.of("core_test", "mana_altar")));
        assertTrue(engine.getRegistries().entities().contains(MioKey.of("core_test", "mana_golem")));
        assertTrue(engine.getRegistries().recipes().contains(MioKey.of("core_test", "ether_wand_recipe")));
        assertTrue(registeredRecipes.contains(MioKey.of("core_test", "ether_wand_recipe")));

        // Verify ASM self-developed bytecode transformer modified TargetHook#computeValue() from 10 -> 42!
        final Class<?> transformedTarget = engine.getPlugin("core_test").orElseThrow().classLoader()
            .loadClass("com.miostest.core.TargetHook");
        final int value = (int) transformedTarget.getMethod("computeValue").invoke(null);
        assertEquals(42, value, "ASM MioBytecodeTransformer must transform computeValue() from 10 to 42");
        assertFalse(engine.getTransformers().getAuditLog().isEmpty());

        // Verify ClassLoader graph isolation: addon_test CAN load exported package, CANNOT load internal package
        final ClassLoader addonCl = engine.getPlugin("addon_test").orElseThrow().classLoader();
        assertNotNull(addonCl.loadClass("com.miostest.core.api.SharedGreeting"));
        assertThrows(ClassNotFoundException.class, () -> addonCl.loadClass("com.miostest.core.internal.SecretImpl"));

        // Verify EventBus ordering (Bukkit-aligned: LOWEST -> NORMAL -> HIGHEST -> MONITOR) & ignoreCancelled
        final SampleEvent evt = new SampleEvent();
        engine.getEventBus().subscribe("core_test", SampleEvent.class, MioEventPriority.LOWEST, false, e -> {
            e.trace.add("lowest");
            e.setCancelled(true);
        });
        engine.getEventBus().subscribe("core_test", SampleEvent.class, MioEventPriority.NORMAL, true, e ->
            e.trace.add("normal-skipped-when-cancelled"));
        engine.getEventBus().subscribe("core_test", SampleEvent.class, MioEventPriority.MONITOR, false, e ->
            e.trace.add("monitor-receives-cancelled"));
        engine.getEventBus().post(evt);
        assertEquals(List.of("lowest", "monitor-receives-cancelled"), evt.trace);

        // Verify Network channel inbound dispatch + outbound reply
        final MioPlayerRef fakePlayer = new FakePlayerRef(sentPayloads);
        final boolean handled = engine.getNetwork().dispatchInbound(
            MioKey.of("core_test", "sync"),
            fakePlayer,
            "hello".getBytes(StandardCharsets.UTF_8)
        );
        assertTrue(handled);
        assertEquals(List.of("core_test:sync:ack:hello"), sentPayloads);

        // Verify Scheduler tick execution (delay=1, period=2 over ticks 1..5 -> fires at ticks 1, 3, 5 = 3 hits)
        final AtomicInteger tickHits = new AtomicInteger();
        engine.getScheduler().runSyncTimer("core_test", 1, 2, tickHits::incrementAndGet);
        for (long t = 1; t <= 5; t++) {
            engine.tick(t);
        }
        assertEquals(3, tickHits.get());

        // Verify Compatibility Report
        final MioCompatibilityReport report = engine.getInterop().generateCompatibilityReport();
        assertEquals("LengPer", report.coreName());
        assertEquals("26.2", report.minecraftVersion());
        assertEquals(2, report.enabledMioPlugins().size());
        assertTrue(report.activeBukkitPlugins().contains("Vault"));
        assertEquals(1, report.registeredItems());
        assertEquals(1, report.registeredTransformers());

        // Verify Hot Reload of addon_test
        final MioReloadResult reloadResult = engine.reloadPlugin("addon_test");
        assertTrue(reloadResult.isSuccess());
        assertEquals(List.of("addon_test"), reloadResult.reloadedPlugins());
        assertEquals(MioPluginState.ENABLED, engine.getPlugin("addon_test").orElseThrow().state());

        // Verify Disable & Shutdown clean teardown
        engine.shutdown();
        assertEquals(org.lengper.mio.api.MioLifecycleStage.STOPPED, engine.getCurrentStage());
        assertEquals(MioPluginState.DISABLED, engine.getPlugin("core_test").orElseThrow().state());
        assertEquals(MioPluginState.DISABLED, engine.getPlugin("addon_test").orElseThrow().state());
    }

    private static void buildCorePluginJar(final Path workDir, final Path targetJar) throws Exception {
        final Path src = workDir.resolve("src");
        final Path out = workDir.resolve("classes");
        Files.createDirectories(out);

        writeSource(src, "com/miostest/core/api/SharedGreeting.java", """
            package com.miostest.core.api;
            public interface SharedGreeting {
                String greet(String name);
            }
            """);

        writeSource(src, "com/miostest/core/internal/SecretImpl.java", """
            package com.miostest.core.internal;
            public final class SecretImpl {
                public static String secret() { return "hidden"; }
            }
            """);

        writeSource(src, "com/miostest/core/TargetHook.java", """
            package com.miostest.core;
            public final class TargetHook {
                public static int computeValue() { return 10; }
            }
            """);

        writeSource(src, "com/miostest/core/Return42Transformer.java", """
            package com.miostest.core;
            import org.lengper.mio.api.bytecode.MioBytecodeTransformer;
            import org.lengper.mio.api.bytecode.MioTransformContext;
            import org.objectweb.asm.*;
            import java.util.Set;

            public final class Return42Transformer implements MioBytecodeTransformer {
                @Override public String id() { return "core_test:return42"; }
                @Override public Set<String> targetClasses() { return Set.of("com.miostest.core.TargetHook"); }
                @Override public byte[] transform(final String className, final byte[] raw, final MioTransformContext ctx) {
                    final ClassReader cr = new ClassReader(raw);
                    final ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
                    cr.accept(new ClassVisitor(Opcodes.ASM9, cw) {
                        @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                            final MethodVisitor mv = super.visitMethod(access, name, desc, sig, ex);
                            if ("computeValue".equals(name)) {
                                return new MethodVisitor(Opcodes.ASM9, mv) {
                                    @Override public void visitIntInsn(int opcode, int operand) {
                                        if (opcode == Opcodes.BIPUSH && operand == 10) {
                                            super.visitIntInsn(Opcodes.BIPUSH, 42);
                                        } else {
                                            super.visitIntInsn(opcode, operand);
                                        }
                                    }
                                };
                            }
                            return mv;
                        }
                    }, 0);
                    return cw.toByteArray();
                }
            }
            """);

        writeSource(src, "com/miostest/core/CoreTestPlugin.java", """
            package com.miostest.core;
            import com.miostest.core.api.SharedGreeting;
            import org.lengper.mio.api.*;
            import org.lengper.mio.api.registry.*;
            import org.lengper.mio.api.service.MioServicePriority;
            import java.nio.charset.StandardCharsets;
            import java.util.List;
            import java.util.Map;

            public final class CoreTestPlugin implements MioPlugin {
                @Override
                public void onRegisterContent(final MioContentContext ctx) {
                    ctx.registerItem(MioItemDefinition.builder(MioKey.of("core_test", "ether_wand"))
                        .displayName("Ether Wand").baseMaterial("BLAZE_ROD").customModelData(1001).build());
                    ctx.registerBlock(MioBlockDefinition.builder(MioKey.of("core_test", "mana_altar"))
                        .displayName("Mana Altar").tickInterval(20).build());
                    ctx.registerEntity(MioEntityDefinition.builder(MioKey.of("core_test", "mana_golem"))
                        .displayName("Mana Golem").maxHealth(60.0).build());
                    ctx.registerRecipe(MioRecipeDefinition.shaped(
                        MioKey.of("core_test", "ether_wand_recipe"),
                        MioKey.of("core_test", "ether_wand"),
                        1,
                        List.of(" G ", " S ", " S "),
                        Map.of('G', MioKey.of("minecraft", "gold_ingot"), 'S', MioKey.of("minecraft", "stick"))
                    ));
                    ctx.registerChannel(MioKey.of("core_test", "sync"), packetCtx ->
                        packetCtx.replyUtf8("ack:" + packetCtx.payloadAsUtf8()));
                }

                @Override
                public void onEnable(final MioPluginContext ctx) {
                    ctx.engine().getServices().register(
                        ctx.container().id(),
                        SharedGreeting.class,
                        name -> "MioHello," + name,
                        MioServicePriority.NORMAL
                    );
                }
            }
            """);

        compileJava(src, out, System.getProperty("java.class.path"));
        final String manifest = """
            {
              "id": "core_test",
              "name": "Core Test",
              "version": "1.0.0",
              "mcVersion": "26.2",
              "entrypoint": "com.miostest.core.CoreTestPlugin",
              "exports": ["com.miostest.core.api"],
              "transformers": ["com.miostest.core.Return42Transformer"],
              "hotReloadable": true
            }
            """;
        packJar(out, manifest, targetJar);
    }

    private static void buildAddonPluginJar(final Path workDir, final Path targetJar, final Path coreJar) throws Exception {
        final Path src = workDir.resolve("src");
        final Path out = workDir.resolve("classes");
        Files.createDirectories(out);

        writeSource(src, "com/miostest/addon/AddonTestPlugin.java", """
            package com.miostest.addon;
            import com.miostest.core.api.SharedGreeting;
            import org.lengper.mio.api.*;

            public final class AddonTestPlugin implements MioPlugin {
                private String greeting;

                @Override
                public void onEnable(final MioPluginContext ctx) {
                    final SharedGreeting svc = ctx.engine().getServices().find(SharedGreeting.class)
                        .orElseThrow(() -> new IllegalStateException("SharedGreeting service missing"));
                    this.greeting = svc.greet("LengPer26.2");
                    if (!"MioHello,LengPer26.2".equals(this.greeting)) {
                        throw new AssertionError("Unexpected greeting: " + this.greeting);
                    }
                }
            }
            """);

        final String cp = System.getProperty("java.class.path") + System.getProperty("path.separator") + coreJar.toAbsolutePath();
        compileJava(src, out, cp);
        final String manifest = """
            {
              "id": "addon_test",
              "name": "Addon Test",
              "version": "1.0.0",
              "mcVersion": "26.2",
              "entrypoint": "com.miostest.addon.AddonTestPlugin",
              "dependencies": [
                {"id": "core_test", "target": "MIO", "optional": false},
                {"id": "Vault", "target": "BUKKIT", "optional": false}
              ],
              "hotReloadable": true
            }
            """;
        packJar(out, manifest, targetJar);
    }

    private static void buildIncompatibleJar(final Path targetJar) throws IOException {
        final String manifest = """
            {
              "id": "old_mc",
              "name": "Old MC Plugin",
              "version": "1.0.0",
              "mcVersion": "1.21.4",
              "entrypoint": "com.example.OldPlugin"
            }
            """;
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(targetJar))) {
            jos.putNextEntry(new JarEntry("mio.json"));
            jos.write(manifest.getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();
        }
    }

    private static void writeSource(final Path srcRoot, final String relPath, final String code) throws IOException {
        final Path file = srcRoot.resolve(relPath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, code, StandardCharsets.UTF_8);
    }

    private static void compileJava(final Path srcRoot, final Path outDir, final String classpath) throws IOException {
        final JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "JDK JavaCompiler required for test");
        final List<String> files = new ArrayList<>();
        try (var stream = Files.walk(srcRoot)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(p -> files.add(p.toAbsolutePath().toString()));
        }
        final List<String> args = new ArrayList<>(List.of("--release", "25", "-cp", classpath, "-d", outDir.toAbsolutePath().toString()));
        args.addAll(files);
        final int rc = compiler.run(null, null, null, args.toArray(new String[0]));
        assertEquals(0, rc, "Dynamic test plugin compilation failed");
    }

    private static void packJar(final Path classesDir, final String manifestJson, final Path targetJar) throws IOException {
        try (OutputStream os = Files.newOutputStream(targetJar); JarOutputStream jos = new JarOutputStream(os)) {
            jos.putNextEntry(new JarEntry("mio.json"));
            jos.write(manifestJson.getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();

            try (var stream = Files.walk(classesDir)) {
                for (final Path p : stream.filter(Files::isRegularFile).toList()) {
                    final String entryName = classesDir.relativize(p).toString().replace('\\', '/');
                    jos.putNextEntry(new JarEntry(entryName));
                    jos.write(Files.readAllBytes(p));
                    jos.closeEntry();
                }
            }
        }
    }

    private static final class FakePlayerRef implements MioPlayerRef {
        private final UUID id = UUID.randomUUID();
        private final List<String> sent;
        private FakePlayerRef(final List<String> sent) { this.sent = sent; }
        @Override public UUID uniqueId() { return this.id; }
        @Override public String name() { return "TestPlayer"; }
        @Override public String worldName() { return "world"; }
        @Override public boolean isOnline() { return true; }
        @Override public boolean hasPermission(final String permission) { return true; }
        @Override public void sendMessage(final String message) {}
        @Override public void sendActionBar(final String message) {}
        @Override public boolean giveCustomItem(final MioKey itemId, final int amount) { return true; }
        @Override public void sendCustomPayload(final MioKey channelId, final byte[] payload) {
            this.sent.add(channelId.asString() + ":" + new String(payload, StandardCharsets.UTF_8));
        }
        @Override public <T> Optional<T> unwrap(final Class<T> type) { return Optional.empty(); }
    }
}
