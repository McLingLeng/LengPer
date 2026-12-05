package org.dreeam.leaf.config.modules.misc;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

/**
 * LengPer 自研澪式插件引擎（Mio Plugin Engine）核心配置模块，自动写入 {@code config/leaf-global.yml}。
 */
public class LengPerMioConfig extends ConfigModule {

    public String basePath() {
        return ConfigCategory.MISC.basePath() + ".lengper-mio";
    }

    public static boolean enabled = true;
    public static String pluginsDirectory = "mio-plugins";
    public static boolean bytecodeTransformEnabled = true;
    public static boolean allowCorePackageTransform = false;
    public static boolean strictMcVersionCheck = true;
    public static boolean bukkitInteropEnabled = true;
    public static boolean modProtocolBridgeEnabled = true;
    public static boolean hotReloadEnabled = true;
    public static boolean debugLogging = false;
    public static boolean requireLengPerClient = true;
    public static int clientHandshakeTimeoutTicks = 100;
    public static String requireClientKickMessage = "§c本服务器运行于 LengPer 26.2，请使用 LengPer 26.2 专属客户端（附带 -javaagent:lengper-client-all.jar）进入服务器以接收澪式插件内容与多核加速。";

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(
            basePath(),
            "LengPer 26.2 self-developed Mio Plugin Engine (mod-like server plugins with full Bukkit/Paper & Mod protocol compatibility).",
            "LengPer 26.2 自研「澪式插件」引擎配置（类模组能力，与传统 Bukkit/Paper 插件及模组协议完全并和运行）。"
        );
        enabled = config.getBoolean(basePath() + ".enabled", enabled);
        pluginsDirectory = config.getString(basePath() + ".plugins-directory", pluginsDirectory);
        bytecodeTransformEnabled = config.getBoolean(basePath() + ".bytecode-transform.enabled", bytecodeTransformEnabled);
        allowCorePackageTransform = config.getBoolean(basePath() + ".bytecode-transform.allow-core-packages", allowCorePackageTransform);
        strictMcVersionCheck = config.getBoolean(basePath() + ".strict-mc-26-2-check", strictMcVersionCheck);
        bukkitInteropEnabled = config.getBoolean(basePath() + ".interop.bukkit-bridge", bukkitInteropEnabled);
        modProtocolBridgeEnabled = config.getBoolean(basePath() + ".interop.mod-protocol-bridge", modProtocolBridgeEnabled);
        hotReloadEnabled = config.getBoolean(basePath() + ".hot-reload.enabled", hotReloadEnabled);
        debugLogging = config.getBoolean(basePath() + ".debug", debugLogging);
        requireLengPerClient = config.getBoolean(basePath() + ".client.require-lengper-client", requireLengPerClient);
        clientHandshakeTimeoutTicks = config.getInt(basePath() + ".client.handshake-timeout-ticks", clientHandshakeTimeoutTicks);
        requireClientKickMessage = config.getString(basePath() + ".client.kick-message", requireClientKickMessage);
    }
}
