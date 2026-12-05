package org.lengper.mio.api;

import org.lengper.mio.api.bytecode.MioTransformerRegistry;
import org.lengper.mio.api.client.MioAssetManifest;
import org.lengper.mio.api.client.MioClientGameplayRegistry;
import org.lengper.mio.api.client.MioClientSyncBundle;
import org.lengper.mio.api.event.MioEventBus;
import org.lengper.mio.api.gui.MioGuiManager;
import org.lengper.mio.api.interop.MioInteropBridge;
import org.lengper.mio.api.network.MioNetworkManager;
import org.lengper.mio.api.registry.MioRegistryManager;
import org.lengper.mio.api.scheduler.MioScheduler;
import org.lengper.mio.api.service.MioServiceBus;
import org.lengper.mio.api.sync.MioAgentStatus;
import org.lengper.mio.api.sync.MioRegistrySnapshot;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * LengPer 自研「澪式插件引擎」（Mio Plugin Engine）主入口。
 * <p>
 * 无论是在澪式插件内部还是在传统 Bukkit / Spigot / Paper / Leaf 插件内部，均可通过
 * {@link #get()} 或 {@code Bukkit.getMioEngine()} 获取当前引擎实例。
 */
public interface MioEngine {

    final class Holder {
        private static final AtomicReference<MioEngine> INSTANCE = new AtomicReference<>();

        private Holder() {
        }

        public static void bind(final MioEngine engine) {
            INSTANCE.set(Objects.requireNonNull(engine, "engine cannot be null"));
        }

        public static void unbind(final MioEngine engine) {
            INSTANCE.compareAndSet(engine, null);
        }

        public static Optional<MioEngine> find() {
            return Optional.ofNullable(INSTANCE.get());
        }
    }

    static MioEngine get() {
        return Holder.find().orElseThrow(() -> new IllegalStateException("LengPer MioEngine is not initialized yet"));
    }

    static Optional<MioEngine> find() {
        return Holder.find();
    }

    default String getCoreName() {
        return MioVersionGuard.CORE_NAME;
    }

    default String getMinecraftVersion() {
        return MioVersionGuard.PINNED_MC_VERSION;
    }

    default String getMioApiVersion() {
        return MioVersionGuard.MIO_API_VERSION;
    }

    MioLifecycleStage getCurrentStage();

    Path getPluginsDirectory();

    Collection<MioPluginContainer> getPlugins();

    List<String> getLoadOrder();

    Optional<MioPluginContainer> getPlugin(String pluginId);

    boolean isPluginEnabled(String pluginId);

    MioRegistryManager getRegistries();

    MioEventBus getEventBus();

    MioServiceBus getServices();

    MioNetworkManager getNetwork();

    MioTransformerRegistry getTransformers();

    MioInteropBridge getInterop();

    MioScheduler getScheduler();

    MioGuiManager getGuiManager();

    MioAgentStatus getAgentStatus();

    MioRegistrySnapshot createRegistrySnapshot();

    String createRegistrySnapshotJson();

    MioClientGameplayRegistry getClientGameplayRegistry();

    org.lengper.mio.api.persistence.MioDataAttachmentService getDataAttachmentService();

    org.lengper.mio.api.command.MioCommandRegistry getCommandRegistry();

    MioAssetManifest getAssetManifest();

    MioClientSyncBundle createClientSyncBundle(String sessionToken);

    boolean enablePlugin(String pluginId);

    boolean disablePlugin(String pluginId);

    MioReloadResult reloadPlugin(String pluginId);

    MioReloadResult reloadAll();
}
