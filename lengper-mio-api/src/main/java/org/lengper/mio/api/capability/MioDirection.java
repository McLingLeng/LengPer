package org.lengper.mio.api.capability;

/**
 * 六向方块/管道交互方向（用于能量、流体与物品管道自动化连接）。
 */
public enum MioDirection {
    NORTH(0, 0, -1),
    SOUTH(0, 0, 1),
    EAST(1, 0, 0),
    WEST(-1, 0, 0),
    UP(0, 1, 0),
    DOWN(0, -1, 0),
    ALL(0, 0, 0);

    private final int dx;
    private final int dy;
    private final int dz;

    MioDirection(final int dx, final int dy, final int dz) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public int dx() { return this.dx; }
    public int dy() { return this.dy; }
    public int dz() { return this.dz; }

    public MioDirection opposite() {
        return switch (this) {
            case NORTH -> SOUTH;
            case SOUTH -> NORTH;
            case EAST -> WEST;
            case WEST -> EAST;
            case UP -> DOWN;
            case DOWN -> UP;
            case ALL -> ALL;
        };
    }
}
