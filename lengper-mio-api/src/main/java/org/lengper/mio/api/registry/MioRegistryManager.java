package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Collection;
import java.util.Optional;

/**
 * 统一内容注册表总控中心：管理所有内建类模组注册表及插件自建扩展注册表。
 */
public interface MioRegistryManager {

    MioKey ITEMS_KEY = MioKey.lengper("items");
    MioKey BLOCKS_KEY = MioKey.lengper("blocks");
    MioKey ENTITIES_KEY = MioKey.lengper("entities");
    MioKey RECIPES_KEY = MioKey.lengper("recipes");
    MioKey ENCHANTMENTS_KEY = MioKey.lengper("enchantments");
    MioKey DATA_COMPONENTS_KEY = MioKey.lengper("data_components");

    MioRegistry<MioItemDefinition> items();

    MioRegistry<MioBlockDefinition> blocks();

    MioRegistry<MioEntityDefinition> entities();

    MioRegistry<MioRecipeDefinition> recipes();

    MioRegistry<MioEnchantmentDefinition> enchantments();

    MioRegistry<MioDataComponentType<?>> dataComponents();

    <T> MioRegistry<T> createCustomRegistry(MioKey registryKey, Class<T> valueType);

    <T> Optional<MioRegistry<T>> getRegistry(MioKey registryKey, Class<T> valueType);

    Collection<MioRegistry<?>> allRegistries();
}
