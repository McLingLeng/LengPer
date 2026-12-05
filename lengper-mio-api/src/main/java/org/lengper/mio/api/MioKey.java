package org.lengper.mio.api;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 澪式插件生态的统一命名空间键（Namespaced Key），格式为 {@code namespace:path}。
 * 例如：{@code arcanetech:aether_blade}、{@code lengper:core}。
 */
public final class MioKey implements Comparable<MioKey> {

    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("^[a-z0-9_.-]+$");
    private static final Pattern PATH_PATTERN = Pattern.compile("^[a-z0-9_./-]+$");

    private final String namespace;
    private final String path;
    private final String asString;
    private final int hashCode;

    private MioKey(final String namespace, final String path) {
        this.namespace = validateNamespace(namespace);
        this.path = validatePath(path);
        this.asString = this.namespace + ":" + this.path;
        this.hashCode = this.asString.hashCode();
    }

    public static MioKey of(final String namespace, final String path) {
        return new MioKey(namespace, path);
    }

    public static MioKey parse(final String raw) {
        Objects.requireNonNull(raw, "key cannot be null");
        final int sep = raw.indexOf(':');
        if (sep < 0) {
            return new MioKey("lengper", raw.toLowerCase(Locale.ROOT));
        }
        if (raw.indexOf(':', sep + 1) >= 0) {
            throw new IllegalArgumentException("Invalid MioKey (multiple ':'): " + raw);
        }
        return new MioKey(raw.substring(0, sep), raw.substring(sep + 1));
    }

    public static MioKey minecraft(final String path) {
        return new MioKey("minecraft", path);
    }

    public static MioKey lengper(final String path) {
        return new MioKey("lengper", path);
    }

    private static String validateNamespace(final String namespace) {
        Objects.requireNonNull(namespace, "namespace cannot be null");
        if (namespace.isEmpty() || !NAMESPACE_PATTERN.matcher(namespace).matches()) {
            throw new IllegalArgumentException("Invalid MioKey namespace '" + namespace + "', must match [a-z0-9_.-]+");
        }
        return namespace;
    }

    private static String validatePath(final String path) {
        Objects.requireNonNull(path, "path cannot be null");
        if (path.isEmpty() || !PATH_PATTERN.matcher(path).matches()) {
            throw new IllegalArgumentException("Invalid MioKey path '" + path + "', must match [a-z0-9_./-]+");
        }
        return path;
    }

    public String namespace() {
        return this.namespace;
    }

    public String path() {
        return this.path;
    }

    public String asString() {
        return this.asString;
    }

    @Override
    public int compareTo(final MioKey other) {
        return this.asString.compareTo(other.asString);
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) return true;
        if (!(o instanceof MioKey other)) return false;
        return this.asString.equals(other.asString);
    }

    @Override
    public int hashCode() {
        return this.hashCode;
    }

    @Override
    public String toString() {
        return this.asString;
    }
}
