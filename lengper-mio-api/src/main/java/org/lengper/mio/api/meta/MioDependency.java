package org.lengper.mio.api.meta;

import java.util.Objects;

/**
 * 澪式插件依赖声明。支持依赖其他澪式插件（{@link Target#MIO}）、传统 Bukkit/Paper 插件（{@link Target#BUKKIT}）或任意一方（{@link Target#ANY}）。
 */
public record MioDependency(
    String id,
    VersionRange versionRange,
    boolean optional,
    Target target
) {
    public enum Target {
        /** 依赖另一个澪式插件 */
        MIO,
        /** 依赖传统 Bukkit/Spigot/Paper/Leaf 插件 */
        BUKKIT,
        /** 任意一方存在即可满足 */
        ANY
    }

    public MioDependency {
        Objects.requireNonNull(id, "dependency id cannot be null");
        if (id.isBlank()) {
            throw new IllegalArgumentException("dependency id cannot be blank");
        }
        versionRange = versionRange == null ? VersionRange.parse("*") : versionRange;
        target = target == null ? Target.MIO : target;
    }
}
