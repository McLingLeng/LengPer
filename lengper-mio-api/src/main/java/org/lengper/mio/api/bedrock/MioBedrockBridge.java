package org.lengper.mio.api.bedrock;

import org.lengper.mio.api.MioKey;

import java.util.UUID;

/**
 * V0.2.0 基岩版（Bedrock Edition）协议兼容桥接接口：
 * 支持基岩版玩家识别、基岩版原生表单（Form UI）下发，以及将澪式插件自定义物品/方块映射为基岩版几何体与贴图。
 */
public interface MioBedrockBridge {

    boolean isBedrockPlayer(UUID playerId);

    String getBedrockProtocolVersion(UUID playerId);

    boolean sendBedrockForm(UUID playerId, String formJson);

    void registerBedrockItemMapping(MioKey javaItemId, String bedrockGeometryId, String bedrockTexturePath);

    int getBedrockPlayerCount();
}
