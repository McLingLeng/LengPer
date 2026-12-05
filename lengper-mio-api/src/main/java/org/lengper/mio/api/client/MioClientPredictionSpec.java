package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;

import java.util.Objects;

/**
 * 声明式客户端物理与交互预测参数（消除高延迟下自定义方块挖掘/自定义武器冷却/移动加速的手感割裂）。
 */
public record MioClientPredictionSpec(
    MioKey targetId,
    TargetKind targetKind,
    float miningSpeedMultiplier,
    float attackCooldownSeconds,
    float movementSpeedMultiplier,
    float jumpBoostMultiplier,
    int breakParticleRgb
) {
    public enum TargetKind {
        ITEM,
        BLOCK,
        EFFECT
    }

    public MioClientPredictionSpec {
        Objects.requireNonNull(targetId, "targetId cannot be null");
        Objects.requireNonNull(targetKind, "targetKind cannot be null");
        miningSpeedMultiplier = Math.max(0.05f, miningSpeedMultiplier);
        attackCooldownSeconds = Math.max(0.0f, attackCooldownSeconds);
        movementSpeedMultiplier = Math.max(0.1f, movementSpeedMultiplier);
        jumpBoostMultiplier = Math.max(0.1f, jumpBoostMultiplier);
    }

    public static MioClientPredictionSpec customWeapon(final MioKey itemId, final float attackCooldownSeconds) {
        return new MioClientPredictionSpec(itemId, TargetKind.ITEM, 1.0f, attackCooldownSeconds, 1.0f, 1.0f, 0xFFFFFF);
    }

    public static MioClientPredictionSpec customBlock(final MioKey blockId, final float miningSpeedMultiplier, final int breakParticleRgb) {
        return new MioClientPredictionSpec(blockId, TargetKind.BLOCK, miningSpeedMultiplier, 0.0f, 1.0f, 1.0f, breakParticleRgb);
    }
}
