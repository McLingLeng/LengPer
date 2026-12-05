package org.lengper.mio.api.registry;

import java.util.UUID;

/**
 * 轻量级实体句柄。
 */
public interface MioEntityRef extends MioHandle {

    UUID uniqueId();

    String entityType();

    MioBlockPos position();

    double health();

    void setHealth(double health);

    boolean isAlive();

    void remove();
}
