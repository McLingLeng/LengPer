package org.lengper.mio.api.registry;

import java.util.Optional;

/**
 * 可解包为底层 Bukkit / Paper / NMS 原生对象的通用句柄接口。
 * 让澪式插件既能编写跨平台纯净代码，又能在需要时直接访问 Paper / Leaf / Minecraft 26.2 原生对象。
 */
public interface MioHandle {

    /**
     * 尝试将当前句柄解包为指定原生类型（例如 {@code org.bukkit.entity.Player} 或 {@code net.minecraft.server.level.ServerPlayer}）。
     */
    <T> Optional<T> unwrap(Class<T> nativeType);
}
