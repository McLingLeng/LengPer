package org.lengper.mio.runtime.registry;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioDataComponentType;
import org.lengper.mio.api.registry.MioEnchantmentDefinition;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioRecipeDefinition;
import org.lengper.mio.api.registry.MioRegistry;
import org.lengper.mio.api.registry.MioRegistryManager;
import org.lengper.mio.runtime.MioServerHost;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一澪式内容注册表管理器实现。
 */
public final class DefaultMioRegistryManager implements MioRegistryManager {

    private final Map<MioKey, DefaultMioRegistry<?>> registries = new ConcurrentHashMap<>();
    private final DefaultMioRegistry<MioItemDefinition> items;
    private final DefaultMioRegistry<MioBlockDefinition> blocks;
    private final DefaultMioRegistry<MioEntityDefinition> entities;
    private final DefaultMioRegistry<MioRecipeDefinition> recipes;
    private final DefaultMioRegistry<MioEnchantmentDefinition> enchantments;
    private final DefaultMioRegistry<MioDataComponentType<?>> dataComponents;

    @SuppressWarnings("unchecked")
    public DefaultMioRegistryManager(final MioServerHost host) {
        Objects.requireNonNull(host, "host cannot be null");
        this.items = registerBuiltIn(new DefaultMioRegistry<>(ITEMS_KEY, MioItemDefinition.class, host::onItemRegistered, host::onItemUnregistered));
        this.blocks = registerBuiltIn(new DefaultMioRegistry<>(BLOCKS_KEY, MioBlockDefinition.class, host::onBlockRegistered, host::onBlockUnregistered));
        this.entities = registerBuiltIn(new DefaultMioRegistry<>(ENTITIES_KEY, MioEntityDefinition.class, host::onEntityRegistered, host::onEntityUnregistered));
        this.recipes = registerBuiltIn(new DefaultMioRegistry<>(RECIPES_KEY, MioRecipeDefinition.class, host::onRecipeRegistered, host::onRecipeUnregistered));
        this.enchantments = registerBuiltIn(new DefaultMioRegistry<>(ENCHANTMENTS_KEY, MioEnchantmentDefinition.class, null, null));
        final Class<MioDataComponentType<?>> dcClass = (Class<MioDataComponentType<?>>) (Class<?>) MioDataComponentType.class;
        this.dataComponents = registerBuiltIn(new DefaultMioRegistry<>(DATA_COMPONENTS_KEY, dcClass, null, null));
    }

    private <T> DefaultMioRegistry<T> registerBuiltIn(final DefaultMioRegistry<T> registry) {
        this.registries.put(registry.key(), registry);
        return registry;
    }

    public void freezeAll() {
        this.registries.values().forEach(DefaultMioRegistry::freeze);
    }

    public void unfreezeAll() {
        this.registries.values().forEach(DefaultMioRegistry::unfreeze);
    }

    public int unregisterAllByOwner(final String ownerPluginId) {
        int total = 0;
        for (final DefaultMioRegistry<?> registry : this.registries.values()) {
            total += registry.unregisterByOwner(ownerPluginId);
        }
        return total;
    }

    @Override
    public MioRegistry<MioItemDefinition> items() {
        return this.items;
    }

    @Override
    public MioRegistry<MioBlockDefinition> blocks() {
        return this.blocks;
    }

    @Override
    public MioRegistry<MioEntityDefinition> entities() {
        return this.entities;
    }

    @Override
    public MioRegistry<MioRecipeDefinition> recipes() {
        return this.recipes;
    }

    @Override
    public MioRegistry<MioEnchantmentDefinition> enchantments() {
        return this.enchantments;
    }

    @Override
    public MioRegistry<MioDataComponentType<?>> dataComponents() {
        return this.dataComponents;
    }

    @Override
    public <T> MioRegistry<T> createCustomRegistry(final MioKey registryKey, final Class<T> valueType) {
        Objects.requireNonNull(registryKey);
        Objects.requireNonNull(valueType);
        final DefaultMioRegistry<T> created = new DefaultMioRegistry<>(registryKey, valueType, null, null);
        final DefaultMioRegistry<?> existing = this.registries.putIfAbsent(registryKey, created);
        if (existing != null) {
            throw new IllegalArgumentException("Registry already exists: " + registryKey);
        }
        return created;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Optional<MioRegistry<T>> getRegistry(final MioKey registryKey, final Class<T> valueType) {
        final DefaultMioRegistry<?> reg = this.registries.get(registryKey);
        if (reg != null && valueType.equals(reg.valueType())) {
            return Optional.of((MioRegistry<T>) reg);
        }
        return Optional.empty();
    }

    @Override
    public Collection<MioRegistry<?>> allRegistries() {
        return List.copyOf(this.registries.values());
    }
}
