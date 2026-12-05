package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.capability.MioCapabilityProvider;

import java.util.Objects;
import java.util.Optional;

/**
 * 澪式自定义方块定义（支持持久化状态、自定义掉落、定时 BlockEntity Tick、活塞保护与跨插件 Capability）。
 */
public final class MioBlockDefinition {

    private final MioKey id;
    private final String baseBlockMaterial;
    private final String displayName;
    private final float hardness;
    private final float blastResistance;
    private final int lightLevel;
    private final boolean requiresCorrectTool;
    private final boolean immovable;
    private final MioKey dropItemId;
    private final int tickInterval;
    private final MioBlockBehavior behavior;
    private final MioCapabilityProvider capabilityProvider;

    private MioBlockDefinition(final Builder builder) {
        this.id = Objects.requireNonNull(builder.id, "block id cannot be null");
        this.baseBlockMaterial = builder.baseBlockMaterial;
        this.displayName = builder.displayName;
        this.hardness = builder.hardness;
        this.blastResistance = builder.blastResistance;
        this.lightLevel = builder.lightLevel;
        this.requiresCorrectTool = builder.requiresCorrectTool;
        this.immovable = builder.immovable;
        this.dropItemId = builder.dropItemId;
        this.tickInterval = builder.tickInterval;
        this.behavior = builder.behavior == null ? MioBlockBehavior.NONE : builder.behavior;
        this.capabilityProvider = builder.capabilityProvider == null ? MioCapabilityProvider.NONE : builder.capabilityProvider;
    }

    public static Builder builder(final MioKey id) {
        return new Builder(id);
    }

    public MioKey id() { return this.id; }
    public String baseBlockMaterial() { return this.baseBlockMaterial; }
    public String displayName() { return this.displayName; }
    public float hardness() { return this.hardness; }
    public float blastResistance() { return this.blastResistance; }
    public int lightLevel() { return this.lightLevel; }
    public boolean requiresCorrectTool() { return this.requiresCorrectTool; }
    public boolean immovable() { return this.immovable; }
    public Optional<MioKey> dropItemId() { return Optional.ofNullable(this.dropItemId); }
    public int tickInterval() { return this.tickInterval; }
    public boolean isTickable() { return this.tickInterval > 0; }
    public MioBlockBehavior behavior() { return this.behavior; }
    public MioCapabilityProvider capabilityProvider() { return this.capabilityProvider; }

    public static final class Builder {
        private final MioKey id;
        private String baseBlockMaterial = "STONE";
        private String displayName;
        private float hardness = 2.0f;
        private float blastResistance = 6.0f;
        private int lightLevel = 0;
        private boolean requiresCorrectTool = true;
        private boolean immovable = false;
        private MioKey dropItemId;
        private int tickInterval = 0;
        private MioBlockBehavior behavior = MioBlockBehavior.NONE;
        private MioCapabilityProvider capabilityProvider = MioCapabilityProvider.NONE;

        private Builder(final MioKey id) {
            this.id = Objects.requireNonNull(id);
            this.displayName = id.path();
        }

        public Builder baseBlockMaterial(final String material) {
            this.baseBlockMaterial = Objects.requireNonNull(material);
            return this;
        }

        public Builder displayName(final String displayName) {
            this.displayName = Objects.requireNonNull(displayName);
            return this;
        }

        public Builder hardness(final float hardness) {
            this.hardness = hardness;
            return this;
        }

        public Builder blastResistance(final float blastResistance) {
            this.blastResistance = blastResistance;
            return this;
        }

        public Builder lightLevel(final int lightLevel) {
            if (lightLevel < 0 || lightLevel > 15) throw new IllegalArgumentException("lightLevel must be 0..15");
            this.lightLevel = lightLevel;
            return this;
        }

        public Builder requiresCorrectTool(final boolean requires) {
            this.requiresCorrectTool = requires;
            return this;
        }

        /** 设为 {@code true} 时禁止活塞推动此方块（适用于机器、反应堆等 BlockEntity） */
        public Builder immovable(final boolean immovable) {
            this.immovable = immovable;
            return this;
        }

        public Builder dropItemId(final MioKey dropItemId) {
            this.dropItemId = dropItemId;
            return this;
        }

        /** 设置定时 Tick 间隔（单位：游戏刻，0 表示不参与 Tick） */
        public Builder tickInterval(final int tickInterval) {
            if (tickInterval < 0) throw new IllegalArgumentException("tickInterval must be >= 0");
            this.tickInterval = tickInterval;
            return this;
        }

        public Builder behavior(final MioBlockBehavior behavior) {
            this.behavior = Objects.requireNonNull(behavior);
            return this;
        }

        public Builder capabilityProvider(final MioCapabilityProvider capabilityProvider) {
            this.capabilityProvider = Objects.requireNonNull(capabilityProvider);
            return this;
        }

        public MioBlockDefinition build() {
            return new MioBlockDefinition(this);
        }
    }
}
