package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 澪式自定义实体定义（基于原版实体承载自定义属性、持久化标识与 AI/Tick 行为）。
 */
public final class MioEntityDefinition {

    private final MioKey id;
    private final String baseEntityType;
    private final String displayName;
    private final double maxHealth;
    private final double movementSpeed;
    private final double attackDamage;
    private final int tickInterval;
    private final Set<String> persistentTags;
    private final MioEntityBehavior behavior;

    private MioEntityDefinition(final Builder builder) {
        this.id = Objects.requireNonNull(builder.id);
        this.baseEntityType = builder.baseEntityType;
        this.displayName = builder.displayName;
        this.maxHealth = builder.maxHealth;
        this.movementSpeed = builder.movementSpeed;
        this.attackDamage = builder.attackDamage;
        this.tickInterval = builder.tickInterval;
        this.persistentTags = Collections.unmodifiableSet(new LinkedHashSet<>(builder.persistentTags));
        this.behavior = builder.behavior == null ? MioEntityBehavior.NONE : builder.behavior;
    }

    public static Builder builder(final MioKey id) {
        return new Builder(id);
    }

    public MioKey id() { return this.id; }
    public String baseEntityType() { return this.baseEntityType; }
    public String displayName() { return this.displayName; }
    public double maxHealth() { return this.maxHealth; }
    public double movementSpeed() { return this.movementSpeed; }
    public double attackDamage() { return this.attackDamage; }
    public int tickInterval() { return this.tickInterval; }
    public Set<String> persistentTags() { return this.persistentTags; }
    public MioEntityBehavior behavior() { return this.behavior; }

    public static final class Builder {
        private final MioKey id;
        private String baseEntityType = "ZOMBIE";
        private String displayName;
        private double maxHealth = 20.0;
        private double movementSpeed = 0.25;
        private double attackDamage = 4.0;
        private int tickInterval = 20;
        private final Set<String> persistentTags = new LinkedHashSet<>();
        private MioEntityBehavior behavior = MioEntityBehavior.NONE;

        private Builder(final MioKey id) {
            this.id = Objects.requireNonNull(id);
            this.displayName = id.path();
        }

        public Builder baseEntityType(final String entityType) {
            this.baseEntityType = Objects.requireNonNull(entityType);
            return this;
        }

        public Builder displayName(final String displayName) {
            this.displayName = Objects.requireNonNull(displayName);
            return this;
        }

        public Builder maxHealth(final double maxHealth) {
            this.maxHealth = maxHealth;
            return this;
        }

        public Builder movementSpeed(final double movementSpeed) {
            this.movementSpeed = movementSpeed;
            return this;
        }

        public Builder attackDamage(final double attackDamage) {
            this.attackDamage = attackDamage;
            return this;
        }

        public Builder tickInterval(final int tickInterval) {
            this.tickInterval = Math.max(0, tickInterval);
            return this;
        }

        public Builder tag(final String tag) {
            this.persistentTags.add(Objects.requireNonNull(tag));
            return this;
        }

        public Builder behavior(final MioEntityBehavior behavior) {
            this.behavior = Objects.requireNonNull(behavior);
            return this;
        }

        public MioEntityDefinition build() {
            return new MioEntityDefinition(this);
        }
    }
}
