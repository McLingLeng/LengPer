package org.lengper.mio.runtime.meta;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.meta.MioDependency;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.meta.SemVer;
import org.lengper.mio.api.meta.VersionRange;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * {@code mio.json} 清单解析与校验器。
 */
public final class MioManifestParser {

    public static final String MANIFEST_ENTRY = "mio.json";
    private static final Gson GSON = new Gson();

    private MioManifestParser() {
    }

    public static MioManifest parseFromJar(final Path jarPath) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            final JarEntry entry = jar.getJarEntry(MANIFEST_ENTRY);
            if (entry == null) {
                throw new IllegalArgumentException("Missing '" + MANIFEST_ENTRY + "' in " + jarPath.getFileName());
            }
            try (InputStream in = jar.getInputStream(entry);
                 Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return parse(reader);
            }
        }
    }

    public static MioManifest parse(final String jsonText) {
        final JsonElement root = JsonParser.parseString(jsonText);
        return parseObject(root);
    }

    public static MioManifest parse(final Reader reader) {
        final JsonElement root = JsonParser.parseReader(reader);
        return parseObject(root);
    }

    private static MioManifest parseObject(final JsonElement root) {
        if (root == null || !root.isJsonObject()) {
            throw new IllegalArgumentException("mio.json root must be a JSON object");
        }
        final JsonObject obj = root.getAsJsonObject();

        final String id = requireString(obj, "id");
        final String name = optString(obj, "name", id);
        final SemVer version = SemVer.parse(requireString(obj, "version"));
        final String mcVersion = optString(obj, "mcVersion", MioVersionGuard.PINNED_MC_VERSION);
        final String apiVersion = optString(obj, "apiVersion", MioVersionGuard.MIO_API_VERSION);
        final String entrypoint = requireString(obj, "entrypoint");
        final String description = optString(obj, "description", "");
        final List<String> authors = optStringList(obj, "authors");
        final String website = optString(obj, "website", "");
        final String license = optString(obj, "license", "MIT");
        final List<MioDependency> dependencies = parseDependencies(obj.get("dependencies"));
        final Set<String> conflicts = new LinkedHashSet<>(optStringList(obj, "conflicts"));
        final Set<String> loadBefore = new LinkedHashSet<>(optStringList(obj, "loadBefore"));
        final Set<String> loadAfter = new LinkedHashSet<>(optStringList(obj, "loadAfter"));
        final Set<String> exports = new LinkedHashSet<>(optStringList(obj, "exports"));
        final List<String> transformers = optStringList(obj, "transformers");
        final List<String> accessWideners = optStringList(obj, "accessWideners");
        final List<String> mixins = optStringList(obj, "mixins");
        final Set<String> channels = new LinkedHashSet<>(optStringList(obj, "channels"));
        final boolean defaultHotReload = transformers.isEmpty() && accessWideners.isEmpty() && mixins.isEmpty();
        final boolean hotReloadable = obj.has("hotReloadable")
            ? obj.get("hotReloadable").getAsBoolean()
            : defaultHotReload;

        return new MioManifest(
            id,
            name,
            version,
            mcVersion,
            apiVersion,
            entrypoint,
            description,
            authors,
            website,
            license,
            dependencies,
            conflicts,
            loadBefore,
            loadAfter,
            exports,
            transformers,
            accessWideners,
            mixins,
            channels,
            hotReloadable
        );
    }

    private static List<MioDependency> parseDependencies(final JsonElement elem) {
        if (elem == null || elem.isJsonNull()) {
            return List.of();
        }
        if (!elem.isJsonArray()) {
            throw new IllegalArgumentException("'dependencies' in mio.json must be a JSON array");
        }
        final List<MioDependency> result = new ArrayList<>();
        final JsonArray array = elem.getAsJsonArray();
        for (final JsonElement item : array) {
            if (item.isJsonPrimitive()) {
                result.add(new MioDependency(item.getAsString(), VersionRange.parse("*"), false, MioDependency.Target.MIO));
            } else if (item.isJsonObject()) {
                final JsonObject dep = item.getAsJsonObject();
                final String depId = requireString(dep, "id");
                final VersionRange range = VersionRange.parse(optString(dep, "version", "*"));
                final boolean optional = dep.has("optional") && dep.get("optional").getAsBoolean();
                final String targetRaw = optString(dep, "target", "MIO").toUpperCase(Locale.ROOT);
                final MioDependency.Target target = MioDependency.Target.valueOf(targetRaw);
                result.add(new MioDependency(depId, range, optional, target));
            } else {
                throw new IllegalArgumentException("Invalid dependency entry in mio.json: " + GSON.toJson(item));
            }
        }
        return result;
    }

    private static String requireString(final JsonObject obj, final String key) {
        final JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull() || !elem.isJsonPrimitive() || elem.getAsString().isBlank()) {
            throw new IllegalArgumentException("Missing required field '" + key + "' in mio.json");
        }
        return elem.getAsString().trim();
    }

    private static String optString(final JsonObject obj, final String key, final String fallback) {
        final JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull()) {
            return fallback;
        }
        return elem.getAsString().trim();
    }

    private static List<String> optStringList(final JsonObject obj, final String key) {
        final JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull()) {
            return List.of();
        }
        if (!elem.isJsonArray()) {
            throw new IllegalArgumentException("Field '" + key + "' in mio.json must be an array");
        }
        final List<String> list = new ArrayList<>();
        for (final JsonElement item : elem.getAsJsonArray()) {
            if (!item.isJsonNull()) {
                final String val = item.getAsString().trim();
                if (!val.isEmpty()) {
                    list.add(val);
                }
            }
        }
        return list;
    }
}
