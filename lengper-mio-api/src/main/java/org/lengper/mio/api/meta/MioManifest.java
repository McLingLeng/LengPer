package org.lengper.mio.api.meta;

import org.lengper.mio.api.MioVersionGuard;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 澪式插件元数据清单，对应每个澪式插件 JAR 根目录下的 {@code mio.json}。
 */
public record MioManifest(
    String id,
    String name,
    SemVer version,
    String mcVersion,
    String apiVersion,
    String entrypoint,
    String description,
    List<String> authors,
    String website,
    String license,
    List<MioDependency> dependencies,
    Set<String> conflicts,
    Set<String> loadBefore,
    Set<String> loadAfter,
    Set<String> exports,
    List<String> transformers,
    List<String> accessWideners,
    List<String> mixins,
    Set<String> channels,
    boolean hotReloadable
) {
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z][a-z0-9_-]{1,63}$");

    public MioManifest {
        Objects.requireNonNull(id, "id cannot be null");
        if (!ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid mio plugin id '" + id + "', must match ^[a-z][a-z0-9_-]{1,63}$");
        }
        name = (name == null || name.isBlank()) ? id : name;
        Objects.requireNonNull(version, "version cannot be null");
        mcVersion = (mcVersion == null || mcVersion.isBlank()) ? MioVersionGuard.PINNED_MC_VERSION : mcVersion;
        apiVersion = (apiVersion == null || apiVersion.isBlank()) ? MioVersionGuard.MIO_API_VERSION : apiVersion;
        Objects.requireNonNull(entrypoint, "entrypoint cannot be null");
        if (entrypoint.isBlank()) {
            throw new IllegalArgumentException("entrypoint cannot be blank");
        }
        description = description == null ? "" : description;
        authors = authors == null ? List.of() : List.copyOf(authors);
        website = website == null ? "" : website;
        license = license == null ? "MIT" : license;
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        conflicts = conflicts == null ? Set.of() : Set.copyOf(conflicts);
        loadBefore = loadBefore == null ? Set.of() : Set.copyOf(loadBefore);
        loadAfter = loadAfter == null ? Set.of() : Set.copyOf(loadAfter);
        exports = exports == null ? Set.of() : Set.copyOf(exports);
        transformers = transformers == null ? List.of() : List.copyOf(transformers);
        accessWideners = accessWideners == null ? List.of() : List.copyOf(accessWideners);
        mixins = mixins == null ? List.of() : List.copyOf(mixins);
        channels = channels == null ? Set.of() : Set.copyOf(channels);
    }

    /** 兼容构造器（无 accessWideners / mixins 字段时使用） */
    public MioManifest(
        final String id,
        final String name,
        final SemVer version,
        final String mcVersion,
        final String apiVersion,
        final String entrypoint,
        final String description,
        final List<String> authors,
        final String website,
        final String license,
        final List<MioDependency> dependencies,
        final Set<String> conflicts,
        final Set<String> loadBefore,
        final Set<String> loadAfter,
        final Set<String> exports,
        final List<String> transformers,
        final Set<String> channels,
        final boolean hotReloadable
    ) {
        this(
            id, name, version, mcVersion, apiVersion, entrypoint, description,
            authors, website, license, dependencies, conflicts, loadBefore, loadAfter,
            exports, transformers, List.of(), List.of(), channels, hotReloadable
        );
    }
}
