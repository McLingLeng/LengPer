package org.lengper.mio.api.registry;

import java.util.Objects;

/**
 * 不可变世界方块坐标。
 */
public record MioBlockPos(String worldName, int x, int y, int z) {
    public MioBlockPos {
        Objects.requireNonNull(worldName, "worldName cannot be null");
    }

    public String encode() {
        return worldName + ":" + x + "," + y + "," + z;
    }

    public static MioBlockPos decode(final String encoded) {
        final int sep = encoded.lastIndexOf(':');
        if (sep <= 0) {
            throw new IllegalArgumentException("Invalid MioBlockPos: " + encoded);
        }
        final String world = encoded.substring(0, sep);
        final String[] coords = encoded.substring(sep + 1).split(",");
        if (coords.length != 3) {
            throw new IllegalArgumentException("Invalid MioBlockPos coords: " + encoded);
        }
        return new MioBlockPos(world, Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]));
    }
}
