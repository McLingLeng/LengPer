package org.lengper.mio.api.service;

/**
 * 服务总线注册条目。
 */
public record MioServiceRegistration<T>(
    Class<T> serviceType,
    T provider,
    String ownerPluginId,
    MioServicePriority priority
) {
}
