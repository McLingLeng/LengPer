package org.lengper.mio.api.sync;

import java.util.List;

/**
 * 与客户端形态解耦的澪式注册表全量同步快照。
 * <p>
 * 无论后续采用自定义客户端、配套协议模组还是纯服务端资源包渲染，均可通过此标准快照在登录或重载阶段获取服务端全部注册内容。
 */
public record MioRegistrySnapshot(
    String coreName,
    String minecraftVersion,
    String mioApiVersion,
    long generatedAtEpochMs,
    List<ItemEntry> items,
    List<BlockEntry> blocks,
    List<EntityEntry> entities,
    List<EnchantmentEntry> enchantments,
    List<String> dataComponents,
    List<String> networkChannels,
    List<String> virtualDataPacks
) {
    public record ItemEntry(String id, String displayName, String baseMaterial, int customModelData, int maxStackSize) {}
    public record BlockEntry(String id, String displayName, String baseMaterial, float hardness, int lightLevel, boolean immovable) {}
    public record EntityEntry(String id, String displayName, String baseEntityType, double maxHealth) {}
    public record EnchantmentEntry(String id, String displayName, int maxLevel, int weight) {}

    public MioRegistrySnapshot {
        items = items == null ? List.of() : List.copyOf(items);
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
        entities = entities == null ? List.of() : List.copyOf(entities);
        enchantments = enchantments == null ? List.of() : List.copyOf(enchantments);
        dataComponents = dataComponents == null ? List.of() : List.copyOf(dataComponents);
        networkChannels = networkChannels == null ? List.of() : List.copyOf(networkChannels);
        virtualDataPacks = virtualDataPacks == null ? List.of() : List.copyOf(virtualDataPacks);
    }
}
