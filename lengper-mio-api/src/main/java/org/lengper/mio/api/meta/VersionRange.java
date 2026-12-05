package org.lengper.mio.api.meta;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 依赖版本区间匹配器，支持：
 * {@code *}, {@code 1.2.3}, {@code >=1.0.0}, {@code <2.0.0}, {@code ^1.2.0}, {@code ~1.2.0},
 * 以及逗号分隔的组合条件（例如 {@code >=1.0.0,<2.0.0}）或区间表示 {@code [1.0.0,2.0.0)}。
 */
public final class VersionRange {

    private final String expression;
    private final List<Predicate<SemVer>> predicates;

    private VersionRange(final String expression, final List<Predicate<SemVer>> predicates) {
        this.expression = expression;
        this.predicates = List.copyOf(predicates);
    }

    public static VersionRange parse(final String raw) {
        if (raw == null || raw.isBlank() || "*".equals(raw.trim())) {
            return new VersionRange("*", List.of(v -> true));
        }
        final String trimmed = raw.trim();
        final List<Predicate<SemVer>> checks = new ArrayList<>();

        // Bracketed Maven-style interval: [1.0.0,2.0.0)
        if ((trimmed.startsWith("[") || trimmed.startsWith("("))
            && (trimmed.endsWith("]") || trimmed.endsWith(")"))
            && trimmed.contains(",")) {
            final boolean incLow = trimmed.startsWith("[");
            final boolean incHigh = trimmed.endsWith("]");
            final String inner = trimmed.substring(1, trimmed.length() - 1);
            final String[] parts = inner.split(",", 2);
            final String lowStr = parts[0].trim();
            final String highStr = parts[1].trim();
            if (!lowStr.isEmpty()) {
                final SemVer low = SemVer.parse(lowStr);
                checks.add(v -> incLow ? v.compareTo(low) >= 0 : v.compareTo(low) > 0);
            }
            if (!highStr.isEmpty()) {
                final SemVer high = SemVer.parse(highStr);
                checks.add(v -> incHigh ? v.compareTo(high) <= 0 : v.compareTo(high) < 0);
            }
            return new VersionRange(trimmed, checks);
        }

        for (final String tokenRaw : trimmed.split(",")) {
            final String token = tokenRaw.trim();
            if (token.isEmpty() || "*".equals(token)) {
                checks.add(v -> true);
            } else if (token.startsWith(">=")) {
                final SemVer target = SemVer.parse(token.substring(2));
                checks.add(v -> v.compareTo(target) >= 0);
            } else if (token.startsWith("<=")) {
                final SemVer target = SemVer.parse(token.substring(2));
                checks.add(v -> v.compareTo(target) <= 0);
            } else if (token.startsWith(">")) {
                final SemVer target = SemVer.parse(token.substring(1));
                checks.add(v -> v.compareTo(target) > 0);
            } else if (token.startsWith("<")) {
                final SemVer target = SemVer.parse(token.substring(1));
                checks.add(v -> v.compareTo(target) < 0);
            } else if (token.startsWith("^")) {
                final SemVer base = SemVer.parse(token.substring(1));
                final SemVer upper = base.major() > 0
                    ? new SemVer(base.major() + 1, 0, 0, "", "")
                    : new SemVer(0, base.minor() + 1, 0, "", "");
                checks.add(v -> v.compareTo(base) >= 0 && v.compareTo(upper) < 0);
            } else if (token.startsWith("~")) {
                final SemVer base = SemVer.parse(token.substring(1));
                final SemVer upper = new SemVer(base.major(), base.minor() + 1, 0, "", "");
                checks.add(v -> v.compareTo(base) >= 0 && v.compareTo(upper) < 0);
            } else if (token.startsWith("=")) {
                final SemVer target = SemVer.parse(token.substring(1));
                checks.add(v -> v.compareTo(target) == 0);
            } else {
                final SemVer target = SemVer.parse(token);
                checks.add(v -> v.compareTo(target) == 0);
            }
        }
        return new VersionRange(trimmed, checks);
    }

    public boolean matches(final SemVer version) {
        Objects.requireNonNull(version, "version cannot be null");
        for (final Predicate<SemVer> predicate : this.predicates) {
            if (!predicate.test(version)) {
                return false;
            }
        }
        return true;
    }

    public String expression() {
        return this.expression;
    }

    @Override
    public String toString() {
        return this.expression;
    }
}
