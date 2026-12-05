package org.lengper.mio.api.service;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 跨生态服务总线：自动与 Bukkit {@code ServicesManager} 双向同步，
 * 让澪式插件与传统 Bukkit/Paper 插件可以零摩擦互调服务接口。
 */
public interface MioServiceBus {

    <T> void register(String ownerPluginId, Class<T> serviceType, T provider, MioServicePriority priority);

    default <T> void register(final String ownerPluginId, final Class<T> serviceType, final T provider) {
        register(ownerPluginId, serviceType, provider, MioServicePriority.NORMAL);
    }

    <T> Optional<T> find(Class<T> serviceType);

    <T> List<MioServiceRegistration<T>> findAll(Class<T> serviceType);

    Collection<Class<?>> knownServices();

    int unregisterAll(String ownerPluginId);
}
