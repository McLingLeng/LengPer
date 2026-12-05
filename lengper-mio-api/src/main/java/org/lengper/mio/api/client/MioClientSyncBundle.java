package org.lengper.mio.api.client;

import org.lengper.mio.api.sync.MioRegistrySnapshot;

import java.util.List;

/**
 * 玩家进服握手成功后，LengPer 26.2 服务端下发给 LengPer 客户端的完整声明式玩法与资产同步总包。
 */
public record MioClientSyncBundle(
    int protocolVersion,
    String serverCoreName,
    String minecraftVersion,
    String sessionToken,
    MioRegistrySnapshot registrySnapshot,
    MioAssetManifest assetManifest,
    List<MioHudDefinition> huds,
    List<MioKeybindDefinition.WireDescriptor> keybinds,
    List<MioClientPredictionSpec> predictions
) {
    public MioClientSyncBundle {
        huds = huds == null ? List.of() : List.copyOf(huds);
        keybinds = keybinds == null ? List.of() : List.copyOf(keybinds);
        predictions = predictions == null ? List.of() : List.copyOf(predictions);
    }
}
