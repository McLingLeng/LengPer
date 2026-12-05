package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Objects;

/**
 * 类模组类型化标签键，例如 {@code #arcanetech:mana_tools}。
 */
public record MioTagKey<T>(MioKey registryKey, MioKey tagId) {
    public MioTagKey {
        Objects.requireNonNull(registryKey, "registryKey cannot be null");
        Objects.requireNonNull(tagId, "tagId cannot be null");
    }

    @Override
    public String toString() {
        return "#" + tagId.asString() + " (" + registryKey.asString() + ")";
    }
}
