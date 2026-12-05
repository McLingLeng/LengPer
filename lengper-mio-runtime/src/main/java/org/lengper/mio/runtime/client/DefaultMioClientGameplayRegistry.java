package org.lengper.mio.runtime.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.client.MioClientGameplayRegistry;
import org.lengper.mio.api.client.MioClientPredictionSpec;
import org.lengper.mio.api.client.MioClientProtocol;
import org.lengper.mio.api.client.MioHudDefinition;
import org.lengper.mio.api.client.MioKeybindDefinition;
import org.lengper.mio.api.client.MioVisualFxSpec;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.runtime.MioServerHost;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 声明式客户端玩法注册中心实现（HUD / 按键 / 物理预测 / 粒子特效）。
 */
public final class DefaultMioClientGameplayRegistry implements MioClientGameplayRegistry {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-ClientGameplay");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private record Owned<T>(String ownerPluginId, T value) {
    }

    private final MioServerHost host;
    private final Map<MioKey, Owned<MioHudDefinition>> huds = new ConcurrentHashMap<>();
    private final Map<MioKey, Owned<MioKeybindDefinition>> keybinds = new ConcurrentHashMap<>();
    private final Map<MioKey, Owned<MioClientPredictionSpec>> predictions = new ConcurrentHashMap<>();
    private final Map<String, Long> keybindLastTriggerMs = new ConcurrentHashMap<>();

    public DefaultMioClientGameplayRegistry(final MioServerHost host) {
        this.host = Objects.requireNonNull(host);
    }

    @Override
    public void registerHud(final String ownerPluginId, final MioHudDefinition hud) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(hud);
        this.huds.put(hud.id(), new Owned<>(ownerPluginId, hud));
    }

    @Override
    public void registerKeybind(final String ownerPluginId, final MioKeybindDefinition keybind) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(keybind);
        this.keybinds.put(keybind.id(), new Owned<>(ownerPluginId, keybind));
    }

    @Override
    public void registerPrediction(final String ownerPluginId, final MioClientPredictionSpec prediction) {
        Objects.requireNonNull(ownerPluginId);
        Objects.requireNonNull(prediction);
        this.predictions.put(prediction.targetId(), new Owned<>(ownerPluginId, prediction));
    }

    @Override
    public Collection<MioHudDefinition> getHuds() {
        return this.huds.values().stream().map(Owned::value).toList();
    }

    @Override
    public Collection<MioKeybindDefinition> getKeybinds() {
        return this.keybinds.values().stream().map(Owned::value).toList();
    }

    @Override
    public Optional<MioKeybindDefinition> getKeybind(final MioKey keybindId) {
        final Owned<MioKeybindDefinition> owned = this.keybinds.get(keybindId);
        return owned == null ? Optional.empty() : Optional.of(owned.value());
    }

    @Override
    public Collection<MioClientPredictionSpec> getPredictions() {
        return this.predictions.values().stream().map(Owned::value).toList();
    }

    public List<MioKeybindDefinition.WireDescriptor> getKeybindWireDescriptors() {
        return this.keybinds.values().stream().map(o -> o.value().toWireDescriptor()).toList();
    }

    @Override
    public void pushHudDelta(final MioPlayerRef player, final MioKey hudId, final Map<String, Object> deltaValues) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(hudId);
        final Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("hudId", hudId.asString());
        packet.put("values", deltaValues == null ? Map.of() : deltaValues);
        final byte[] bytes = GSON.toJson(packet).getBytes(StandardCharsets.UTF_8);
        this.host.sendCustomPayload(player, MioClientProtocol.CHANNEL_HUD_DELTA, bytes);
    }

    @Override
    public void emitVisualFx(final MioPlayerRef player, final MioVisualFxSpec fx, final double x, final double y, final double z) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(fx);
        final Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("fxId", fx.fxId().asString());
        packet.put("particleType", fx.particleType());
        packet.put("count", fx.count());
        packet.put("spreadRadius", fx.spreadRadius());
        packet.put("speed", fx.speed());
        packet.put("colorRgb", fx.colorRgb());
        packet.put("soundEvent", fx.soundEvent());
        packet.put("volume", fx.volume());
        packet.put("pitch", fx.pitch());
        packet.put("x", x);
        packet.put("y", y);
        packet.put("z", z);
        final byte[] bytes = GSON.toJson(packet).getBytes(StandardCharsets.UTF_8);
        this.host.sendCustomPayload(player, MioClientProtocol.CHANNEL_FX_EMIT, bytes);
    }

    /**
     * 处理客户端上报的自定义按键触发请求，内置冷却防抖保护。
     */
    public boolean dispatchKeybindTrigger(final MioPlayerRef player, final MioKey keybindId) {
        final Owned<MioKeybindDefinition> owned = this.keybinds.get(keybindId);
        if (owned == null) {
            return false;
        }
        final MioKeybindDefinition def = owned.value();
        final long cooldownMs = def.cooldownTicks() * 50L;
        if (cooldownMs > 0) {
            final String cdKey = player.uniqueId() + "|" + keybindId.asString();
            final long now = System.currentTimeMillis();
            final Long last = this.keybindLastTriggerMs.get(cdKey);
            if (last != null && (now - last) < cooldownMs) {
                return false;
            }
            this.keybindLastTriggerMs.put(cdKey, now);
        }
        try {
            def.onPress().accept(player);
            return true;
        } catch (Throwable t) {
            LOGGER.error("Error executing Mio keybind '{}' for player {}", keybindId, player.name(), t);
            return false;
        }
    }

    public void clearPlayerCooldowns(final UUID playerId) {
        final String prefix = playerId + "|";
        this.keybindLastTriggerMs.keySet().removeIf(k -> k.startsWith(prefix));
    }

    @Override
    public int unregisterAll(final String ownerPluginId) {
        int count = 0;
        final int hBefore = this.huds.size();
        this.huds.values().removeIf(o -> o.ownerPluginId().equals(ownerPluginId));
        count += (hBefore - this.huds.size());

        final int kBefore = this.keybinds.size();
        this.keybinds.values().removeIf(o -> o.ownerPluginId().equals(ownerPluginId));
        count += (kBefore - this.keybinds.size());

        final int pBefore = this.predictions.size();
        this.predictions.values().removeIf(o -> o.ownerPluginId().equals(ownerPluginId));
        count += (pBefore - this.predictions.size());
        return count;
    }
}
