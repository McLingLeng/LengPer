package org.lengper.mio.api;

import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.network.MioNetworkChannel;
import org.lengper.mio.api.network.MioPacketHandler;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioDataComponentType;
import org.lengper.mio.api.registry.MioEnchantmentDefinition;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioRecipeDefinition;
import org.lengper.mio.api.registry.MioRegistryManager;
import org.slf4j.Logger;

/**
 * 类模组内容注册阶段上下文，所有通过本上下文注册的条目均自动绑定至所属澪式插件，支持热重载与卸载自动回收。
 */
public interface MioContentContext {

    MioEngine engine();

    MioPluginContainer container();

    MioManifest manifest();

    Logger logger();

    MioRegistryManager registries();

    /**
     * 使用当前插件 ID 作为命名空间构建 {@link MioKey}。
     */
    default MioKey key(final String path) {
        return MioKey.of(manifest().id(), path);
    }

    MioItemDefinition registerItem(MioItemDefinition item);

    MioBlockDefinition registerBlock(MioBlockDefinition block);

    MioEntityDefinition registerEntity(MioEntityDefinition entity);

    MioRecipeDefinition registerRecipe(MioRecipeDefinition recipe);

    MioEnchantmentDefinition registerEnchantment(MioEnchantmentDefinition enchantment);

    <T> MioDataComponentType<T> registerDataComponent(MioDataComponentType<T> component);

    MioNetworkChannel registerChannel(MioKey channelId, MioPacketHandler handler);
}
