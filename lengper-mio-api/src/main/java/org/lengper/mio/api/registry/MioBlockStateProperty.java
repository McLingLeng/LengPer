package org.lengper.mio.api.registry;

import java.util.List;
import java.util.Objects;

/**
 * 真方块状态属性定义（支撑机器朝向 {@code facing}、AE2 线缆六面连接、楼梯/半砖多态方块）。
 */
public record MioBlockStateProperty(
    String name,
    PropertyKind kind,
    List<String> allowedValues,
    String defaultValue
) {
    public enum PropertyKind {
        DIRECTION_HORIZONTAL,
        DIRECTION_6WAY,
        BOOLEAN,
        INT_RANGE,
        ENUM
    }

    public MioBlockStateProperty {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        allowedValues = List.copyOf(allowedValues == null ? List.of() : allowedValues);
    }

    public static MioBlockStateProperty horizontalFacing() {
        return new MioBlockStateProperty("facing", PropertyKind.DIRECTION_HORIZONTAL, List.of("north", "south", "west", "east"), "north");
    }

    public static MioBlockStateProperty bool(final String name, final boolean defaultValue) {
        return new MioBlockStateProperty(name, PropertyKind.BOOLEAN, List.of("true", "false"), Boolean.toString(defaultValue));
    }
}
