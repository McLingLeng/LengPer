package org.lengper.server;

import io.papermc.paper.plugin.configuration.PluginMeta;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginBase;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginLoader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lengper.mio.api.MioVersionGuard;

import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.logging.Logger;

/**
 * LengPer 内建核心宿主虚拟插件：用于向 Bukkit {@code PluginManager}、{@code ServicesManager}
 * 注册澪式内容监听器与共享服务，确保传统 Bukkit/Paper 插件对澪式生态的完全兼容性。
 */
public final class LengPerCorePlugin extends PluginBase {

    private final Server server;
    private final PluginDescriptionFile description;
    private final File dataFolder;
    private final Logger logger;
    private final FileConfiguration config = new YamlConfiguration();
    private volatile boolean enabled = true;
    private boolean naggable = true;

    public LengPerCorePlugin(final Server server, final File dataFolder) {
        this.server = server;
        this.dataFolder = dataFolder;
        this.description = new PluginDescriptionFile(
            "LengPerMioCore",
            MioVersionGuard.MIO_API_VERSION,
            LengPerCorePlugin.class.getName()
        );
        this.logger = Logger.getLogger("LengPerMioCore");
    }

    public void setEnabled(final boolean enabled) {
        this.enabled = enabled;
    }

    @Override public @NotNull File getDataFolder() { return this.dataFolder; }
    @Override @Deprecated public @NotNull PluginDescriptionFile getDescription() { return this.description; }
    @Override public @NotNull PluginMeta getPluginMeta() { return this.description; }
    @Override public @NotNull FileConfiguration getConfig() { return this.config; }
    @Override public @Nullable InputStream getResource(final @NotNull String filename) { return null; }
    @Override public void saveConfig() {}
    @Override public void saveDefaultConfig() {}
    @Override public void saveResource(final @NotNull String resourcePath, final boolean replace) {}
    @Override public void reloadConfig() {}
    @Override @Deprecated public @NotNull PluginLoader getPluginLoader() { throw new UnsupportedOperationException("LengPerMioCore is a built-in core module"); }
    @Override public @NotNull Server getServer() { return this.server; }
    @Override public boolean isEnabled() { return this.enabled; }
    @Override public void onDisable() { this.enabled = false; }
    @Override public void onLoad() {}
    @Override public void onEnable() { this.enabled = true; }
    @Override public boolean isNaggable() { return this.naggable; }
    @Override public void setNaggable(final boolean canNag) { this.naggable = canNag; }
    @Override public @Nullable ChunkGenerator getDefaultWorldGenerator(final @NotNull String worldName, final @Nullable String id) { return null; }
    @Override public @Nullable BiomeProvider getDefaultBiomeProvider(final @NotNull String worldName, final @Nullable String id) { return null; }
    @Override public @NotNull Logger getLogger() { return this.logger; }

    @Override
    public boolean onCommand(final @NotNull CommandSender sender, final @NotNull Command command, final @NotNull String label, final @NotNull String[] args) {
        return false;
    }

    @Override
    public @Nullable List<String> onTabComplete(final @NotNull CommandSender sender, final @NotNull Command command, final @NotNull String alias, final @NotNull String[] args) {
        return List.of();
    }

    @Override
    public @NotNull LifecycleEventManager<Plugin> getLifecycleManager() {
        throw new UnsupportedOperationException("LengPerMioCore manages its own Mio lifecycle");
    }
}
