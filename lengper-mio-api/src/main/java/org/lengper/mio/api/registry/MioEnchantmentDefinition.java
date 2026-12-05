package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Objects;
import java.util.Set;

/**
 * 澪式自定义附魔定义。
 */
public record MioEnchantmentDefinition(
    MioKey id,
    String displayName,
    int maxLevel,
    int weight,
    Set<String> applicableTargets,
    Set<MioKey> conflicts
) {
    public MioEnchantmentDefinition {
        Objects.requireNonNull(id, "enchantment id cannot be null");
        displayName = (displayName == null || displayName.isBlank()) ? id.path() : displayName;
        if (maxLevel < 1) throw new IllegalArgumentException("maxLevel must be >= 1");
        applicableTargets = applicableTargets == null ? Set.of() : Set.copyOf(applicableTargets);
        conflicts = conflicts == null ? Set.of() : Set.copyOf(conflicts);
    }
}
