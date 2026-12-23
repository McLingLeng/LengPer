package org.lengper.mio.runtime;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.gui.MioGuiDefinition;
import org.lengper.mio.api.gui.MioGuiManager;
import org.lengper.mio.api.gui.MioGuiSession;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.api.registry.MioRecipeDefinition;
import org.lengper.mio.api.service.MioServicePriority;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 服务端宿主桥接 SPI：由 LengPer (Leaf 26.2) 服务端实现，将自研澪式引擎对接至真实的 Minecraft 26.2、
 * Paper/Bukkit 插件系统与 Leaf 模组协议层；离线单元测试时可使用 {@link #STANDALONE}。
 */
public interface MioServerHost {

    MioServerHost STANDALONE = new MioServerHost() {};

    default boolean isBukkitPluginPresent(final String pluginName) {
        return false;
    }

    default Set<String> getBukkitPluginNames() {
        return Set.of();
    }

    default Optional<Object> getBukkitPlugin(final String pluginName) {
        return Optional.empty();
    }

    default Set<String> getActiveModProtocolNamespaces() {
        return Set.of();
    }

    default Optional<Class<?>> resolveHostSharedClass(final String className) {
        try {
            return Optional.of(Class.forName(className, false, getClass().getClassLoader()));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        }
    }

    default <T> void onServiceRegistered(final String ownerPluginId, final Class<T> serviceType, final T provider, final MioServicePriority priority) {
    }

    default void onServiceUnregistered(final String ownerPluginId, final Class<?> serviceType) {
    }

    default <T> Optional<T> lookupHostService(final Class<T> serviceType) {
        return Optional.empty();
    }

    default void onItemRegistered(final String ownerPluginId, final MioItemDefinition item) {
    }

    default void onItemUnregistered(final MioKey itemId) {
    }

    default void onBlockRegistered(final String ownerPluginId, final MioBlockDefinition block) {
    }

    default void onBlockUnregistered(final MioKey blockId) {
    }

    default void onEntityRegistered(final String ownerPluginId, final MioEntityDefinition entity) {
    }

    default void onEntityUnregistered(final MioKey entityId) {
    }

    default void onRecipeRegistered(final String ownerPluginId, final MioRecipeDefinition recipe) {
    }

    default void onRecipeUnregistered(final MioKey recipeId) {
    }

    default void onChannelRegistered(final String ownerPluginId, final MioKey channelId) {
    }

    default void onChannelUnregistered(final MioKey channelId) {
    }

    default void sendCustomPayload(final MioPlayerRef player, final MioKey channelId, final byte[] payload) {
        player.sendCustomPayload(channelId, payload);
    }

    default void broadcastCustomPayload(final MioKey channelId, final byte[] payload) {
    }

    default Optional<Object> createNativeItemStack(final MioKey itemId, final int amount) {
        return Optional.empty();
    }

    default Optional<MioKey> identifyNativeItemStack(final Object nativeItemStack) {
        return Optional.empty();
    }

    default List<String> getMountedVirtualDataPacks() {
        return List.of();
    }

    /**
     * 尝试将任务提交至宿主的区域并行计算池（4x4 区块空间分区，多核计算 + 主线程预算提交）。
     *
     * @return {@code true} 表示已接受（任务将在区域计算池执行）；
     *         {@code false} 表示宿主不支持或未激活区域调度，调用方应安全降级（回主线程同步执行）。
     */
    default boolean submitRegionTask(final int chunkX, final int chunkZ, final Runnable task) {
        return false;
    }

    default MioGuiManager getGuiManager() {
        return NOOP_GUI_MANAGER;
    }

    MioGuiManager NOOP_GUI_MANAGER = new MioGuiManager() {
        @Override
        public Optional<MioGuiSession> openGui(final MioPlayerRef player, final MioGuiDefinition definition, final Map<String, Object> initialState) {
            return Optional.empty();
        }

        @Override
        public Optional<MioGuiSession> getActiveSession(final UUID playerId) {
            return Optional.empty();
        }

        @Override
        public int activeSessionCount() {
            return 0;
        }
    };
}
