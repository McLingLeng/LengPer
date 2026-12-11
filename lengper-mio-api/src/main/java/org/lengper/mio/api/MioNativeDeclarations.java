package org.lengper.mio.api;

import org.lengper.mio.api.registry.MioBlockDefinition;

/**
 * {@code PRE_BOOTSTRAP} 阶段原生方块提前声明通道（早于 {@code Bootstrap.bootStrap()} 固化 {@code Block.BLOCK_STATE_REGISTRY}）。
 */
@FunctionalInterface
public interface MioNativeDeclarations {

    MioNativeDeclarations NONE = block -> {};

    void declareBlock(MioBlockDefinition block);
}
