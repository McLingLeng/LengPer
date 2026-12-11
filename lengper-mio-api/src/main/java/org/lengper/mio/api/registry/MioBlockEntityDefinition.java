package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.List;
import java.util.Objects;

/**
 * 真 {@code BlockEntityType} 定义与增量同步原语（支撑 1000+ 机器实体同时 Tick 且重进状态不丢失）。
 */
public record MioBlockEntityDefinition(
    MioKey id,
    List<MioKey> validBlocks,
    int tickInterval,
    boolean syncIncrementalOnDirty
) {
    public MioBlockEntityDefinition {
        Objects.requireNonNull(id, "id");
        validBlocks = List.copyOf(validBlocks == null ? List.of() : validBlocks);
    }
}
