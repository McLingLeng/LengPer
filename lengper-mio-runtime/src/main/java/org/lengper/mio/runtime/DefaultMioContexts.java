package org.lengper.mio.runtime;

import org.lengper.mio.api.MioBootstrapContext;
import org.lengper.mio.api.MioContentContext;
import org.lengper.mio.api.MioEngine;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.MioPluginContext;
import org.lengper.mio.api.bytecode.MioTransformerRegistry;
import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.interop.MioInteropBridge;
import org.lengper.mio.api.meta.MioManifest;
import org.lengper.mio.api.network.MioNetworkChannel;
import org.lengper.mio.api.network.MioNetworkManager;
import org.lengper.mio.api.network.MioPacketHandler;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioDataComponentType;
import org.lengper.mio.api.registry.MioEnchantmentDefinition;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioRecipeDefinition;
import org.lengper.mio.api.registry.MioRegistryManager;
import org.lengper.mio.api.scheduler.MioScheduler;
import org.lengper.mio.api.service.MioServiceBus;
import org.slf4j.Logger;

import java.nio.file.Path;

/**
 * 澪式插件各阶段上下文默认实现集合。
 */
final class DefaultMioContexts {

    private DefaultMioContexts() {
    }

    static MioBootstrapContext bootstrapContext(final MioEngine engine, final MioPluginContainer container) {
        return new MioBootstrapContext() {
            @Override public MioEngine engine() { return engine; }
            @Override public MioPluginContainer container() { return container; }
            @Override public MioManifest manifest() { return container.manifest(); }
            @Override public Logger logger() { return container.logger(); }
            @Override public Path dataDirectory() { return container.dataDirectory(); }
            @Override public MioTransformerRegistry transformers() { return engine.getTransformers(); }
            @Override public org.lengper.mio.api.MioNativeDeclarations nativeDeclarations() {
                return engine instanceof LengPerMioEngine e ? e.nativeDeclarations() : org.lengper.mio.api.MioNativeDeclarations.NONE;
            }
        };
    }

    static MioContentContext contentContext(final MioEngine engine, final MioPluginContainer container) {
        final String ownerId = container.id();
        return new MioContentContext() {
            @Override public MioEngine engine() { return engine; }
            @Override public MioPluginContainer container() { return container; }
            @Override public MioManifest manifest() { return container.manifest(); }
            @Override public Logger logger() { return container.logger(); }
            @Override public MioRegistryManager registries() { return engine.getRegistries(); }

            @Override
            public MioItemDefinition registerItem(final MioItemDefinition item) {
                return engine.getRegistries().items().register(ownerId, item.id(), item);
            }

            @Override
            public MioBlockDefinition registerBlock(final MioBlockDefinition block) {
                return engine.getRegistries().blocks().register(ownerId, block.id(), block);
            }

            @Override
            public MioEntityDefinition registerEntity(final MioEntityDefinition entity) {
                return engine.getRegistries().entities().register(ownerId, entity.id(), entity);
            }

            @Override
            public MioRecipeDefinition registerRecipe(final MioRecipeDefinition recipe) {
                return engine.getRegistries().recipes().register(ownerId, recipe.id(), recipe);
            }

            @Override
            public MioEnchantmentDefinition registerEnchantment(final MioEnchantmentDefinition enchantment) {
                return engine.getRegistries().enchantments().register(ownerId, enchantment.id(), enchantment);
            }

            @Override
            public <T> MioDataComponentType<T> registerDataComponent(final MioDataComponentType<T> component) {
                engine.getRegistries().dataComponents().register(ownerId, component.id(), component);
                return component;
            }

            @Override
            public MioNetworkChannel registerChannel(final MioKey channelId, final MioPacketHandler handler) {
                return engine.getNetwork().registerChannel(ownerId, channelId, handler);
            }
        };
    }

    static MioPluginContext pluginContext(final MioEngine engine, final MioPluginContainer container) {
        return new MioPluginContext() {
            @Override public MioEngine engine() { return engine; }
            @Override public MioPluginContainer container() { return container; }
            @Override public MioManifest manifest() { return container.manifest(); }
            @Override public Logger logger() { return container.logger(); }
            @Override public Path dataDirectory() { return container.dataDirectory(); }
            @Override public MioRegistryManager registries() { return engine.getRegistries(); }
            @Override public MioEventBus eventBus() { return engine.getEventBus(); }
            @Override public MioServiceBus services() { return engine.getServices(); }
            @Override public MioNetworkManager network() { return engine.getNetwork(); }
            @Override public MioInteropBridge interop() { return engine.getInterop(); }
            @Override public MioScheduler scheduler() { return engine.getScheduler(); }
        };
    }
}
