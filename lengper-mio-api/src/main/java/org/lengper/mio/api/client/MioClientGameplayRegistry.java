package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 声明式客户端玩法注册中心：
 * 澪式插件在服务端注册 HUD 覆盖层、自定义按键、物理预测规则，并在运行时向在线 LengPer 客户端推送轻量 HUD 增量与视觉特效。
 */
public interface MioClientGameplayRegistry {

    void registerHud(String ownerPluginId, MioHudDefinition hud);

    void registerKeybind(String ownerPluginId, MioKeybindDefinition keybind);

    void registerPrediction(String ownerPluginId, MioClientPredictionSpec prediction);

    Collection<MioHudDefinition> getHuds();

    Collection<MioKeybindDefinition> getKeybinds();

    Optional<MioKeybindDefinition> getKeybind(MioKey keybindId);

    Collection<MioClientPredictionSpec> getPredictions();

    /** 向指定在线 LengPer 客户端实时推送 HUD 状态增量（如魔力、能量、冷却进度） */
    void pushHudDelta(MioPlayerRef player, MioKey hudId, Map<String, Object> deltaValues);

    /** 向指定在线 LengPer 客户端触发一次声明式粒子/音效特效（由客户端多核粒子引擎渲染） */
    void emitVisualFx(MioPlayerRef player, MioVisualFxSpec fx, double x, double y, double z);

    /** 清理指定插件注册的全部客户端声明式玩法内容 */
    int unregisterAll(String ownerPluginId);
}
