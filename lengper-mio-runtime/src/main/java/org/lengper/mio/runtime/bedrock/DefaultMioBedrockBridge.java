package org.lengper.mio.runtime.bedrock;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.bedrock.MioBedrockBridge;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * V0.2.0 基岩版协议兼容运行时实现：
 * 管理基岩版玩家会话、表单（Form）下发通道与 Java ⇄ Bedrock 自定义物品/方块资产映射。
 */
public final class DefaultMioBedrockBridge implements MioBedrockBridge {

    private final Map<UUID, String> bedrockSessions = new ConcurrentHashMap<>();
    private final Map<MioKey, BedrockAssetMapping> itemMappings = new ConcurrentHashMap<>();
    private volatile BiConsumer<UUID, String> formSender = (uuid, json) -> {};

    public record BedrockAssetMapping(String geometryId, String texturePath) {
    }

    public void registerBedrockSession(final UUID playerId, final String protocolVersion) {
        this.bedrockSessions.put(playerId, protocolVersion == null ? "1.21+" : protocolVersion);
    }

    public void unregisterBedrockSession(final UUID playerId) {
        this.bedrockSessions.remove(playerId);
    }

    public void setFormSender(final BiConsumer<UUID, String> formSender) {
        this.formSender = formSender == null ? (u, j) -> {} : formSender;
    }

    @Override
    public boolean isBedrockPlayer(final UUID playerId) {
        return playerId != null && this.bedrockSessions.containsKey(playerId);
    }

    @Override
    public String getBedrockProtocolVersion(final UUID playerId) {
        return this.bedrockSessions.getOrDefault(playerId, "unknown");
    }

    @Override
    public boolean sendBedrockForm(final UUID playerId, final String formJson) {
        if (!isBedrockPlayer(playerId) || formJson == null || formJson.isBlank()) {
            return false;
        }
        this.formSender.accept(playerId, formJson);
        return true;
    }

    @Override
    public void registerBedrockItemMapping(final MioKey javaItemId, final String bedrockGeometryId, final String bedrockTexturePath) {
        if (javaItemId != null) {
            this.itemMappings.put(javaItemId, new BedrockAssetMapping(bedrockGeometryId, bedrockTexturePath));
        }
    }

    @Override
    public int getBedrockPlayerCount() {
        return this.bedrockSessions.size();
    }
}
