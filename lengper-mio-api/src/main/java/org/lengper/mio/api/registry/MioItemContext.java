package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Map;
import java.util.Optional;

/**
 * 自定义物品交互上下文。
 */
public record MioItemContext(
    MioKey itemId,
    MioPlayerRef player,
    int amount,
    Optional<MioBlockPos> targetBlock,
    Optional<MioEntityRef> targetEntity,
    Map<String, Object> customData
) {
    public MioItemContext {
        targetBlock = targetBlock == null ? Optional.empty() : targetBlock;
        targetEntity = targetEntity == null ? Optional.empty() : targetEntity;
        customData = customData == null ? Map.of() : customData;
    }
}
