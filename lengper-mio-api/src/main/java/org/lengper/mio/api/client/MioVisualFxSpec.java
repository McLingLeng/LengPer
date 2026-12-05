package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;

import java.util.Objects;

/**
 * 声明式客户端视觉粒子与音效特效指令（由服务端触发，客户端多核粒子管线本地渲染，不占用主线程网络带宽）。
 */
public record MioVisualFxSpec(
    MioKey fxId,
    String particleType,
    int count,
    float spreadRadius,
    float speed,
    int colorRgb,
    String soundEvent,
    float volume,
    float pitch
) {
    public MioVisualFxSpec {
        Objects.requireNonNull(fxId, "fxId cannot be null");
        particleType = (particleType == null || particleType.isBlank()) ? "minecraft:end_rod" : particleType;
        count = Math.max(1, Math.min(5000, count));
        spreadRadius = Math.max(0.0f, spreadRadius);
        speed = Math.max(0.0f, speed);
        soundEvent = soundEvent == null ? "" : soundEvent;
    }
}
