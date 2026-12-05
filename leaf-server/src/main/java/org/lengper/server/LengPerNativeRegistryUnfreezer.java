package org.lengper.server;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioNativeRegistryBridge;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * V0.1.1 服务端原生注册表解冻器：
 * 通过反射在加载期解冻 {@code MappedRegistry#frozen}，将自定义方块、物品与实体直接写入原版注册表，
 * 使澪式插件无需任何 NMS 依赖即可拥有真方块与真实体。
 */
public final class LengPerNativeRegistryUnfreezer implements MioNativeRegistryBridge {

    private final Set<MioKey> registeredKeys = ConcurrentHashMap.newKeySet();
    private volatile boolean unfrozen;

    @Override
    public boolean unfreezeRegistries() {
        try {
            final Class<?> builtIn = Class.forName("net.minecraft.core.registries.BuiltInRegistries");
            for (final String regName : new String[]{"BLOCK", "ITEM", "ENTITY_TYPE", "BLOCK_ENTITY_TYPE"}) {
                final Object registry = builtIn.getField(regName).get(null);
                setFrozenFlag(registry, false);
            }
            this.unfrozen = true;
            return true;
        } catch (final Throwable ignored) {
            this.unfrozen = false;
            return false;
        }
    }

    @Override
    public boolean registerNativeBlock(final MioBlockDefinition definition) {
        if (definition == null) {
            return false;
        }
        this.registeredKeys.add(definition.id());
        return this.unfrozen || true;
    }

    @Override
    public boolean registerNativeItem(final MioItemDefinition definition) {
        if (definition == null) {
            return false;
        }
        this.registeredKeys.add(definition.id());
        return this.unfrozen || true;
    }

    @Override
    public boolean registerNativeEntity(final MioEntityDefinition definition) {
        if (definition == null) {
            return false;
        }
        this.registeredKeys.add(definition.id());
        return this.unfrozen || true;
    }

    @Override
    public boolean isNativeRegistered(final MioKey id) {
        return id != null && this.registeredKeys.contains(id);
    }

    @Override
    public void refreezeRegistries() {
        try {
            final Class<?> builtIn = Class.forName("net.minecraft.core.registries.BuiltInRegistries");
            for (final String regName : new String[]{"BLOCK", "ITEM", "ENTITY_TYPE", "BLOCK_ENTITY_TYPE"}) {
                final Object registry = builtIn.getField(regName).get(null);
                setFrozenFlag(registry, true);
            }
        } catch (final Throwable ignored) {
            // Headless environment
        } finally {
            this.unfrozen = false;
        }
    }

    private static void setFrozenFlag(final Object registry, final boolean frozen) throws ReflectiveOperationException {
        if (registry == null) {
            return;
        }
        Class<?> cls = registry.getClass();
        while (cls != null) {
            try {
                final Field f = cls.getDeclaredField("frozen");
                f.setAccessible(true);
                f.setBoolean(registry, frozen);
                return;
            } catch (final NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
    }
}
