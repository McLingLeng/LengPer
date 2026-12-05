package org.lengper.mio.runtime.service;

import org.lengper.mio.api.service.MioServiceBus;
import org.lengper.mio.api.service.MioServicePriority;
import org.lengper.mio.api.service.MioServiceRegistration;
import org.lengper.mio.runtime.MioServerHost;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 跨生态服务总线实现：
 * <ol>
 *   <li>自动同步至宿主（Bukkit {@code ServicesManager}）并支持回退查询传统插件服务；</li>
 *   <li>对接口类型服务自动包裹热重载透明动态代理（{@link Proxy}）：即使传统 Bukkit 插件缓存了服务引用，
 *   在澪式插件执行 {@code /mio reload} 后也能原子无感切换至新实例，避免类加载器泄漏与引用失效。</li>
 * </ol>
 */
public final class DefaultMioServiceBus implements MioServiceBus {

    private record ProxySlotKey(Class<?> serviceType, String ownerPluginId) {
    }

    private record ProxySlot(Object proxyInstance, AtomicReference<Object> targetRef) {
    }

    private final Map<Class<?>, List<MioServiceRegistration<?>>> registrations = new ConcurrentHashMap<>();
    private final Map<ProxySlotKey, ProxySlot> hotSwapProxies = new ConcurrentHashMap<>();
    private final MioServerHost host;

    public DefaultMioServiceBus(final MioServerHost host) {
        this.host = Objects.requireNonNull(host);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> void register(final String ownerPluginId, final Class<T> serviceType, final T provider, final MioServicePriority priority) {
        Objects.requireNonNull(ownerPluginId, "ownerPluginId cannot be null");
        Objects.requireNonNull(serviceType, "serviceType cannot be null");
        Objects.requireNonNull(provider, "provider cannot be null");
        Objects.requireNonNull(priority, "priority cannot be null");

        final T exposedProvider;
        if (serviceType.isInterface()) {
            final ProxySlotKey key = new ProxySlotKey(serviceType, ownerPluginId);
            final ProxySlot slot = this.hotSwapProxies.computeIfAbsent(key, ignored -> {
                final AtomicReference<Object> ref = new AtomicReference<>(provider);
                final Object proxy = Proxy.newProxyInstance(
                    serviceType.getClassLoader(),
                    new Class<?>[]{serviceType},
                    (p, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return switch (method.getName()) {
                                case "toString" -> "MioServiceProxy[" + serviceType.getSimpleName() + "@" + ownerPluginId + "]";
                                case "hashCode" -> System.identityHashCode(p);
                                case "equals" -> args != null && args.length == 1 && p == args[0];
                                default -> method.invoke(this, args);
                            };
                        }
                        final Object currentTarget = ref.get();
                        if (currentTarget == null) {
                            throw new IllegalStateException(
                                "Mio service '" + serviceType.getName() + "' owned by '" + ownerPluginId + "' is currently unloaded"
                            );
                        }
                        try {
                            return method.invoke(currentTarget, args);
                        } catch (InvocationTargetException ite) {
                            throw ite.getCause() != null ? ite.getCause() : ite;
                        }
                    }
                );
                return new ProxySlot(proxy, ref);
            });
            slot.targetRef().set(provider);
            exposedProvider = (T) slot.proxyInstance();
        } else {
            exposedProvider = provider;
        }

        final MioServiceRegistration<T> reg = new MioServiceRegistration<>(serviceType, exposedProvider, ownerPluginId, priority);
        final List<MioServiceRegistration<?>> list = this.registrations.computeIfAbsent(serviceType, ignored -> new CopyOnWriteArrayList<>());
        list.removeIf(existing -> existing.ownerPluginId().equals(ownerPluginId));
        list.add(reg);
        this.host.onServiceRegistered(ownerPluginId, serviceType, exposedProvider, priority);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Optional<T> find(final Class<T> serviceType) {
        Objects.requireNonNull(serviceType);
        final List<MioServiceRegistration<?>> list = this.registrations.get(serviceType);
        if (list != null && !list.isEmpty()) {
            return list.stream()
                .max(Comparator.comparingInt(r -> r.priority().ordinal()))
                .map(r -> (T) r.provider());
        }
        return this.host.lookupHostService(serviceType);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> List<MioServiceRegistration<T>> findAll(final Class<T> serviceType) {
        final List<MioServiceRegistration<?>> list = this.registrations.get(serviceType);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        final List<MioServiceRegistration<T>> copy = new ArrayList<>(list.size());
        for (final MioServiceRegistration<?> reg : list) {
            copy.add((MioServiceRegistration<T>) reg);
        }
        copy.sort(Comparator.comparingInt((MioServiceRegistration<T> r) -> r.priority().ordinal()).reversed());
        return List.copyOf(copy);
    }

    @Override
    public Collection<Class<?>> knownServices() {
        return List.copyOf(this.registrations.keySet());
    }

    @Override
    public int unregisterAll(final String ownerPluginId) {
        int removed = 0;
        // Clear proxy delegates so unloaded ClassLoader can be GC'd while keeping proxy shell ready for hot-reload rebind
        for (final Map.Entry<ProxySlotKey, ProxySlot> entry : this.hotSwapProxies.entrySet()) {
            if (entry.getKey().ownerPluginId().equals(ownerPluginId)) {
                entry.getValue().targetRef().set(null);
            }
        }
        for (final Map.Entry<Class<?>, List<MioServiceRegistration<?>>> entry : this.registrations.entrySet()) {
            final int before = entry.getValue().size();
            entry.getValue().removeIf(r -> r.ownerPluginId().equals(ownerPluginId));
            final int diff = before - entry.getValue().size();
            if (diff > 0) {
                removed += diff;
                this.host.onServiceUnregistered(ownerPluginId, entry.getKey());
            }
            if (entry.getValue().isEmpty()) {
                this.registrations.remove(entry.getKey(), entry.getValue());
            }
        }
        return removed;
    }
}
