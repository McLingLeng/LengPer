package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Map;
import java.util.Optional;

/**
 * 自定义方块交互与 Tick 上下文，内建持久化状态字典（类模组 BlockEntity NBT/PDC 状态）。
 */
public record MioBlockContext(
    MioKey blockId,
    MioBlockPos position,
    Optional<MioPlayerRef> actor,
    Map<String, Object> blockEntityData,
    long serverTick
) {
    public MioBlockContext {
        actor = actor == null ? Optional.empty() : actor;
    }
}
