package org.lengper.mio.runtime;

import org.junit.jupiter.api.Test;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.meta.MioDependency;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.meta.SemVer;
import org.lengper.mio.api.meta.VersionRange;
import org.lengper.mio.runtime.meta.MioDependencyResolver;
import org.lengper.mio.runtime.meta.MioManifestParser;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MioManifestAndDependencyTest {

    @Test
    void strictVersionGuardAcceptsOnly262() {
        assertTrue(MioVersionGuard.isCompatibleMinecraftVersion("26.2"));
        assertTrue(MioVersionGuard.isCompatibleMinecraftVersion("26.2.x"));
        assertFalse(MioVersionGuard.isCompatibleMinecraftVersion("1.21.4"));
        assertFalse(MioVersionGuard.isCompatibleMinecraftVersion("26.1"));
        assertFalse(MioVersionGuard.isCompatibleMinecraftVersion("26.3"));
        assertDoesNotThrow(() -> MioVersionGuard.assertPinnedVersion("26.2"));
        assertThrows(IllegalStateException.class, () -> MioVersionGuard.assertPinnedVersion("26.1"));
    }

    @Test
    void mioKeyValidation() {
        final MioKey key = MioKey.parse("arcanetech:mana_crystal");
        assertEquals("arcanetech", key.namespace());
        assertEquals("mana_crystal", key.path());
        assertEquals("arcanetech:mana_crystal", key.asString());
        assertEquals(MioKey.of("lengper", "default_ns"), MioKey.parse("default_ns"));
        assertThrows(IllegalArgumentException.class, () -> MioKey.parse("Invalid:Key"));
        assertThrows(IllegalArgumentException.class, () -> MioKey.parse("a:b:c"));
    }

    @Test
    void manifestParserValidatesFieldsAndDefaults() {
        final String json = """
            {
              "id": "arcane_tech",
              "name": "Arcane Tech",
              "version": "1.2.0",
              "mcVersion": "26.2",
              "entrypoint": "org.example.ArcanePlugin",
              "authors": ["LengPer"],
              "exports": ["org.example.api"],
              "transformers": ["org.example.HookTransformer"],
              "dependencies": [
                {"id": "core_lib", "version": ">=1.0.0", "target": "MIO", "optional": false},
                {"id": "Vault", "target": "BUKKIT", "optional": true}
              ],
              "hotReloadable": true
            }
            """;
        final MioManifest manifest = MioManifestParser.parse(json);
        assertEquals("arcane_tech", manifest.id());
        assertEquals("26.2", manifest.mcVersion());
        assertEquals(SemVer.parse("1.2.0"), manifest.version());
        assertEquals(2, manifest.dependencies().size());
        assertEquals(MioDependency.Target.MIO, manifest.dependencies().get(0).target());
        assertEquals(MioDependency.Target.BUKKIT, manifest.dependencies().get(1).target());
        assertTrue(manifest.dependencies().get(1).optional());
        assertTrue(manifest.exports().contains("org.example.api"));
        assertTrue(manifest.hotReloadable());
    }

    @Test
    void dependencyResolverOrdersTopologicallyAndDetectsCycles() {
        final MioManifest base = manifest("base_lib", List.of());
        final MioManifest mid = manifest("mid_mod", List.of(
            new MioDependency("base_lib", VersionRange.parse(">=1.0.0"), false, MioDependency.Target.MIO)
        ));
        final MioManifest app = manifest("app_mod", List.of(
            new MioDependency("mid_mod", VersionRange.parse("*"), false, MioDependency.Target.MIO),
            new MioDependency("WorldEdit", VersionRange.parse("*"), false, MioDependency.Target.BUKKIT)
        ));

        final MioDependencyResolver.ResolutionResult ok = MioDependencyResolver.resolve(
            Map.of("app_mod", app, "mid_mod", mid, "base_lib", base),
            Set.of("WorldEdit")::contains,
            true
        );
        assertTrue(ok.rejectedPlugins().isEmpty());
        assertEquals(List.of("base_lib", "mid_mod", "app_mod"), ok.loadOrder());

        // Missing required Bukkit plugin fails cleanly without crashing healthy plugins
        final MioDependencyResolver.ResolutionResult missingBukkit = MioDependencyResolver.resolve(
            Map.of("app_mod", app, "mid_mod", mid, "base_lib", base),
            name -> false,
            true
        );
        assertTrue(missingBukkit.rejectedPlugins().containsKey("app_mod"));
        assertEquals(List.of("base_lib", "mid_mod"), missingBukkit.loadOrder());

        // Cyclic dependency detection
        final MioManifest cycA = manifest("cyc_a", List.of(
            new MioDependency("cyc_b", VersionRange.parse("*"), false, MioDependency.Target.MIO)
        ));
        final MioManifest cycB = manifest("cyc_b", List.of(
            new MioDependency("cyc_a", VersionRange.parse("*"), false, MioDependency.Target.MIO)
        ));
        final MioDependencyResolver.ResolutionResult cyclic = MioDependencyResolver.resolve(
            Map.of("cyc_a", cycA, "cyc_b", cycB),
            name -> false,
            true
        );
        assertEquals(2, cyclic.rejectedPlugins().size());
        assertTrue(cyclic.loadOrder().isEmpty());
    }

    private static MioManifest manifest(final String id, final List<MioDependency> deps) {
        return new MioManifest(
            id, id, SemVer.parse("1.0.0"), "26.2", "1.0.0", "org.test." + id,
            "desc", List.of("tester"), "", "MIT", deps,
            Set.of(), Set.of(), Set.of(), Set.of(), List.of(), Set.of(), true
        );
    }
}
