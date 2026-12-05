package org.lengper.mio.api.meta;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量级 Semantic Versioning 2.0 解析与比较实现。
 */
public record SemVer(int major, int minor, int patch, String preRelease, String buildMetadata)
    implements Comparable<SemVer> {

    private static final Pattern PATTERN = Pattern.compile(
        "^(0|[1-9]\\d*)(?:\\.(0|[1-9]\\d*))?(?:\\.(0|[1-9]\\d*))?(?:-([0-9A-Za-z.-]+))?(?:\\+([0-9A-Za-z.-]+))?$"
    );

    public SemVer {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("Version numbers must be non-negative");
        }
        preRelease = preRelease == null ? "" : preRelease;
        buildMetadata = buildMetadata == null ? "" : buildMetadata;
    }

    public static SemVer parse(final String raw) {
        Objects.requireNonNull(raw, "version string cannot be null");
        final Matcher matcher = PATTERN.matcher(raw.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid SemVer: '" + raw + "'");
        }
        final int maj = Integer.parseInt(matcher.group(1));
        final int min = matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : 0;
        final int pat = matcher.group(3) != null ? Integer.parseInt(matcher.group(3)) : 0;
        final String pre = matcher.group(4) != null ? matcher.group(4) : "";
        final String bld = matcher.group(5) != null ? matcher.group(5) : "";
        return new SemVer(maj, min, pat, pre, bld);
    }

    public boolean isPreRelease() {
        return !this.preRelease.isEmpty();
    }

    @Override
    public int compareTo(final SemVer other) {
        int cmp = Integer.compare(this.major, other.major);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(this.minor, other.minor);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(this.patch, other.patch);
        if (cmp != 0) return cmp;
        if (this.preRelease.isEmpty() && other.preRelease.isEmpty()) return 0;
        if (this.preRelease.isEmpty()) return 1;
        if (other.preRelease.isEmpty()) return -1;
        return this.preRelease.compareTo(other.preRelease);
    }

    @Override
    public String toString() {
        final StringBuilder sb = new StringBuilder();
        sb.append(major).append('.').append(minor).append('.').append(patch);
        if (!preRelease.isEmpty()) sb.append('-').append(preRelease);
        if (!buildMetadata.isEmpty()) sb.append('+').append(buildMetadata);
        return sb.toString();
    }
}
