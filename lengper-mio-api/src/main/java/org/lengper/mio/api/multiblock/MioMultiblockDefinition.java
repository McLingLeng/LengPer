package org.lengper.mio.api.multiblock;

import org.lengper.mio.api.MioKey;

import java.util.List;
import java.util.Objects;

/**
 * 声明式多方块结构模板（支撑格雷高炉、机械动力风车、通用机械裂变堆等）。
 */
public record MioMultiblockDefinition(
    MioKey id,
    int sizeX,
    int sizeY,
    int sizeZ,
    List<String> layerPatterns
) {
    public MioMultiblockDefinition {
        Objects.requireNonNull(id, "id");
        layerPatterns = List.copyOf(layerPatterns == null ? List.of() : layerPatterns);
    }
}
