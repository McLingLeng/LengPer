package org.lengper.mio.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lengper.mio.api.MioContentContext;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioPlugin;
import org.lengper.mio.api.MioPluginContext;
import org.lengper.mio.api.capability.MioCapability;
import org.lengper.mio.api.capability.MioCapabilityProvider;
import org.lengper.mio.api.capability.MioDirection;
import org.lengper.mio.api.capability.MioEnergyStorage;
import org.lengper.mio.api.capability.SimpleMioEnergyStorage;
import org.lengper.mio.api.gui.MioGuiDefinition;
import org.lengper.mio.api.gui.MioGuiSlot;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.meta.SemVer;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.service.MioServicePriority;
import org.lengper.mio.api.sync.MioAgentStatus;
import org.lengper.mio.api.sync.MioRegistrySnapshot;
import org.lengper.mio.runtime.meta.MioManifestParser;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class MioModLoaderCapabilitiesTest {

    public interface GreetingService {
        String greet(String name);
    }

    @Test
    void manifestParsesAccessWidenersAndMixins() {
        final String json = """
            {
              "id": "hypercore",
              "name": "HyperCore",
              "version": "1.0.0",
              "mcVersion": "26.2",
              "apiVersion": "1.0.0",
              "entrypoint": "org.example.HyperCore",
              "accessWideners": ["hypercore.mio.aw"],
              "mixins": ["org.example.mixin.ServerTickMixin", "org.example.mixin.DamageMixin"]
            }
            """;
        final MioManifest manifest = MioManifestParser.parse(json);
        assertEquals(List.of("hypercore.mio.aw"), manifest.accessWideners());
        assertEquals(List.of("org.example.mixin.ServerTickMixin", "org.example.mixin.DamageMixin"), manifest.mixins());
        assertFalse(manifest.hotReloadable(), "Plugins declaring accessWideners/mixins default hotReloadable=false");
    }

    @Test
    void serviceBusProvidesTransparentHotReloadProxy(@TempDir final Path tempDir) {
        final LengPerMioEngine engine = new LengPerMioEngine(
            MioRuntimeConfig.defaults(tempDir),
            MioServerHost.STANDALONE,
            getClass().getClassLoader()
        );
        try {
            engine.getServices().register("demo", GreetingService.class, name -> "v1:" + name, MioServicePriority.NORMAL);

            // External Bukkit plugin caches this service reference once at startup
            final GreetingService cachedRef = engine.getServices().find(GreetingService.class).orElseThrow();
            assertEquals("v1:LengPer", cachedRef.greet("LengPer"));

            // Simulate plugin teardown during /mio reload
            engine.getServices().unregisterAll("demo");
            assertThrows(IllegalStateException.class, () -> cachedRef.greet("LengPer"));

            // Simulate reloaded plugin re-registering v2 implementation
            engine.getServices().register("demo", GreetingService.class, name -> "v2:" + name, MioServicePriority.NORMAL);
            final GreetingService afterReloadRef = engine.getServices().find(GreetingService.class).orElseThrow();

            // EXACT SAME proxy instance transparently routes to v2!
            assertSame(cachedRef, afterReloadRef);
            assertEquals("v2:LengPer", cachedRef.greet("LengPer"));
        } finally {
            engine.shutdown();
        }
    }

    @Test
    void capabilityEnergyStorageAndBlockCapabilityLookup() {
        final Map<String, Object> blockEntityData = new ConcurrentHashMap<>();
        final MioBlockDefinition machine = MioBlockDefinition.builder(MioKey.of("tech", "battery"))
            .displayName("Energy Cell")
            .immovable(true)
            .capabilityProvider(new MioCapabilityProvider() {
                @Override
                public <T> Optional<T> getCapability(final MioCapability<T> cap, final MioDirection side, final Map<String, Object> data) {
                    if (cap.equals(MioCapability.ENERGY) && side != MioDirection.DOWN) {
                        return Optional.of(cap.type().cast(SimpleMioEnergyStorage.backedBy(data, "ae", 1000L, 100L, 50L)));
                    }
                    return Optional.empty();
                }
            })
            .build();

        assertTrue(machine.immovable());
        assertTrue(machine.capabilityProvider().getCapability(MioCapability.ENERGY, MioDirection.DOWN, blockEntityData).isEmpty());

        final MioEnergyStorage energy = machine.capabilityProvider()
            .getCapability(MioCapability.ENERGY, MioDirection.UP, blockEntityData)
            .orElseThrow();

        // Simulate receive does not mutate backing map
        assertEquals(100L, energy.receiveEnergy(250L, true));
        assertEquals(0L, energy.getEnergyStored());

        // Real receive respects maxReceive=100 and persists directly into blockEntityData
        assertEquals(100L, energy.receiveEnergy(250L, false));
        assertEquals(100L, blockEntityData.get("ae"));

        // Extract respects maxExtract=50
        assertEquals(50L, energy.extractEnergy(80L, false));
        assertEquals(50L, energy.getEnergyStored());
        assertEquals(50L, blockEntityData.get("ae"));
    }

    @Test
    void declarativeGuiDefinitionAndRegistrySnapshotJson(@TempDir final Path tempDir) {
        final AtomicInteger clicks = new AtomicInteger();
        final MioGuiDefinition gui = MioGuiDefinition.builder(MioKey.of("tech", "panel"))
            .title("Machine Panel")
            .rows(3)
            .refreshIntervalTicks(5)
            .slot(13, MioGuiSlot.button("NETHER_STAR", "Boost", List.of("Line 1"), ctx -> clicks.incrementAndGet()))
            .build();

        assertEquals(27, gui.size());
        assertEquals(5, gui.refreshIntervalTicks());
        assertEquals("NETHER_STAR", gui.initialSlots().get(13).material());

        final LengPerMioEngine engine = new LengPerMioEngine(
            MioRuntimeConfig.defaults(tempDir),
            new MioServerHost() {
                @Override
                public List<String> getMountedVirtualDataPacks() {
                    return List.of("lengper-mio/arcanetech");
                }
            },
            getClass().getClassLoader()
        );
        try {
            engine.preBootstrap();
            engine.bootstrap();
            engine.registerEmbeddedPlugin(
                new MioManifest(
                    "snapmod", "SnapMod", SemVer.parse("1.0.0"), "26.2", "1.0.0", "SnapMod",
                    "", List.of(), "", "MIT", List.of(), Set.of(), Set.of(), Set.of(),
                    Set.of(), List.of(), List.of(), List.of(), Set.of(), true
                ),
                new MioPlugin() {
                    @Override
                    public void onRegisterContent(final MioContentContext ctx) {
                        final MioItemDefinition def = MioItemDefinition.builder(MioKey.of("snapmod", "core"))
                            .displayName("Quantum Core").baseMaterial("DIAMOND").customModelData(999).build();
                        ctx.registries().items().register("snapmod", def.id(), def);
                    }

                    @Override
                    public void onEnable(final MioPluginContext ctx) {
                    }
                }
            );
            engine.registerContent();
            engine.enableAll();
            engine.serverStarted();

            assertEquals(MioAgentStatus.DETACHED, engine.getAgentStatus());
            final MioRegistrySnapshot snapshot = engine.createRegistrySnapshot();
            assertEquals("LengPer", snapshot.coreName());
            assertEquals("26.2", snapshot.minecraftVersion());
            assertEquals(1, snapshot.items().size());
            assertEquals("snapmod:core", snapshot.items().getFirst().id());
            assertEquals(List.of("lengper-mio/arcanetech"), snapshot.virtualDataPacks());

            final String json = engine.createRegistrySnapshotJson();
            assertTrue(json.contains("\"snapmod:core\""));
            assertTrue(json.contains("\"lengper-mio/arcanetech\""));
        } finally {
            engine.shutdown();
        }
    }
}
