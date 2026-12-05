package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 澪式自定义物品定义（类模组物品注册项）。
 * 通过底层原版材质映射 + CustomModelData + PersistentDataContainer 实现对原版客户端、资源包与客户端模组的全兼容。
 */
public final class MioItemDefinition {

    private final MioKey id;
    private final String baseMaterial;
    private final int customModelData;
    private final String displayName;
    private final List<String> lore;
    private final int maxStackSize;
    private final int maxDurability;
    private final Map<String, Double> attributes;
    private final Set<MioKey> tags;
    private final MioItemBehavior behavior;

    private MioItemDefinition(final Builder builder) {
        this.id = Objects.requireNonNull(builder.id, "item id cannot be null");
        this.baseMaterial = builder.baseMaterial;
        this.customModelData = builder.customModelData;
        this.displayName = builder.displayName;
        this.lore = List.copyOf(builder.lore);
        this.maxStackSize = builder.maxStackSize;
        this.maxDurability = builder.maxDurability;
        this.attributes = Collections.unmodifiableMap(new LinkedHashMap<>(builder.attributes));
        this.tags = Collections.unmodifiableSet(new LinkedHashSet<>(builder.tags));
        this.behavior = builder.behavior == null ? MioItemBehavior.NONE : builder.behavior;
    }

    public static Builder builder(final MioKey id) {
        return new Builder(id);
    }

    public MioKey id() { return this.id; }
    public String baseMaterial() { return this.baseMaterial; }
    public int customModelData() { return this.customModelData; }
    public String displayName() { return this.displayName; }
    public List<String> lore() { return this.lore; }
    public int maxStackSize() { return this.maxStackSize; }
    public int maxDurability() { return this.maxDurability; }
    public Map<String, Double> attributes() { return this.attributes; }
    public Set<MioKey> tags() { return this.tags; }
    public MioItemBehavior behavior() { return this.behavior; }

    public static final class Builder {
        private final MioKey id;
        private String baseMaterial = "PAPER";
        private int customModelData = 0;
        private String displayName;
        private final List<String> lore = new ArrayList<>();
        private int maxStackSize = 64;
        private int maxDurability = 0;
        private final Map<String, Double> attributes = new LinkedHashMap<>();
        private final Set<MioKey> tags = new LinkedHashSet<>();
        private MioItemBehavior behavior = MioItemBehavior.NONE;

        private Builder(final MioKey id) {
            this.id = Objects.requireNonNull(id, "id cannot be null");
            this.displayName = id.path();
        }

        public Builder baseMaterial(final String material) {
            this.baseMaterial = Objects.requireNonNull(material);
            return this;
        }

        public Builder customModelData(final int customModelData) {
            this.customModelData = customModelData;
            return this;
        }

        public Builder displayName(final String displayName) {
            this.displayName = Objects.requireNonNull(displayName);
            return this;
        }

        public Builder lore(final String... lines) {
            Collections.addAll(this.lore, lines);
            return this;
        }

        public Builder maxStackSize(final int size) {
            if (size < 1 || size > 99) throw new IllegalArgumentException("maxStackSize must be 1..99");
            this.maxStackSize = size;
            return this;
        }

        public Builder maxDurability(final int durability) {
            if (durability < 0) throw new IllegalArgumentException("maxDurability must be >= 0");
            this.maxDurability = durability;
            return this;
        }

        public Builder attribute(final String attributeName, final double value) {
            this.attributes.put(Objects.requireNonNull(attributeName), value);
            return this;
        }

        public Builder tag(final MioKey tagKey) {
            this.tags.add(Objects.requireNonNull(tagKey));
            return this;
        }

        public Builder behavior(final MioItemBehavior behavior) {
            this.behavior = Objects.requireNonNull(behavior);
            return this;
        }

        public MioItemDefinition build() {
            return new MioItemDefinition(this);
        }
    }
}
