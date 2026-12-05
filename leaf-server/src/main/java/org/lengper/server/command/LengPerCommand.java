package org.lengper.server.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.jspecify.annotations.Nullable;
import org.lengper.mio.api.MioEngine;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.MioReloadResult;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.interop.MioCompatibilityReport;
import org.lengper.mio.api.sync.MioAgentStatus;
import org.lengper.mio.api.sync.MioRegistrySnapshot;
import org.lengper.mio.runtime.LengPerMioEngine;
import org.lengper.mio.runtime.client.MioServerClientSyncCoordinator;
import org.lengper.server.LengPerBootstrap;
import org.lengper.server.LengPerVirtualDataPackMount;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * LengPer 核心与自研澪式插件管理命令：{@code /lengper} 与别名 {@code /mio}。
 */
public final class LengPerCommand extends Command {

    public static final String COMMAND_LABEL = "lengper";
    public static final String BASE_PERM = "lengper.command.admin";

    private static final List<String> SUBCOMMANDS = List.of(
        "list", "info", "registry", "agent", "datapacks", "snapshot", "clients", "give", "reload", "enable", "disable", "interop", "version"
    );

    public LengPerCommand() {
        super(
            COMMAND_LABEL,
            "LengPer 26.2 核心与自研澪式插件（Mio Plugin）管理指令",
            "/lengper <list|info|registry|agent|datapacks|snapshot|clients|give|reload|enable|disable|interop|version>",
            List.of("mio")
        );
        this.setPermission(BASE_PERM);
        final Permission perm = new Permission(BASE_PERM, PermissionDefault.OP);
        if (Bukkit.getServer().getPluginManager().getPermission(BASE_PERM) == null) {
            Bukkit.getServer().getPluginManager().addPermission(perm);
        }
    }

    @Override
    public boolean execute(final CommandSender sender, final String commandLabel, final String[] args) {
        if (!testPermission(sender)) {
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender, commandLabel);
            return true;
        }

        final MioEngine engine = LengPerBootstrap.getEngine();
        final String sub = args[0].toLowerCase(Locale.ROOT);

        return switch (sub) {
            case "list" -> handleList(sender, engine);
            case "info" -> handleInfo(sender, engine, args);
            case "registry" -> handleRegistry(sender, engine, args);
            case "agent" -> handleAgent(sender, engine);
            case "datapacks" -> handleDataPacks(sender);
            case "snapshot" -> handleSnapshot(sender, engine);
            case "clients" -> handleClients(sender, engine);
            case "give" -> handleGive(sender, engine, args);
            case "reload" -> handleReload(sender, engine, args);
            case "enable" -> handleToggle(sender, engine, args, true);
            case "disable" -> handleToggle(sender, engine, args, false);
            case "interop" -> handleInterop(sender, engine);
            case "version", "ver" -> handleVersion(sender, engine);
            default -> {
                sendHelp(sender, commandLabel);
                yield true;
            }
        };
    }

    @Override
    public List<String> tabComplete(
        final CommandSender sender,
        final String alias,
        final String[] args,
        final @Nullable Location location
    ) {
        if (!testPermissionSilent(sender)) {
            return List.of();
        }
        final MioEngine engine = LengPerBootstrap.getEngine();
        if (args.length == 1) {
            return filterPrefix(SUBCOMMANDS, args[0]);
        }
        final String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "info", "reload", "enable", "disable" ->
                    filterPrefix(engine.getPlugins().stream().map(MioPluginContainer::id).toList(), args[1]);
                case "registry" ->
                    filterPrefix(List.of("items", "blocks", "entities", "recipes", "channels", "transformers"), args[1]);
                case "give" ->
                    filterPrefix(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
                default -> List.of();
            };
        }
        if (args.length == 3 && "give".equals(sub)) {
            final List<String> itemKeys = engine.getRegistries().items().keys().stream().map(MioKey::asString).toList();
            return filterPrefix(itemKeys, args[2]);
        }
        return List.of();
    }

    private boolean handleList(final CommandSender sender, final MioEngine engine) {
        final var plugins = engine.getPlugins();
        sender.sendMessage(Component.text(
            "=== LengPer Mio Plugins (" + plugins.size() + ") [Stage: " + engine.getCurrentStage() + "] ===",
            NamedTextColor.AQUA
        ));
        if (plugins.isEmpty()) {
            sender.sendMessage(Component.text("  (暂无已加载的澪式插件，可将 .mio.jar 放入 mio-plugins/ 目录)", NamedTextColor.GRAY));
            return true;
        }
        for (final MioPluginContainer c : plugins) {
            final NamedTextColor color = switch (c.state()) {
                case ENABLED -> NamedTextColor.GREEN;
                case FAILED -> NamedTextColor.RED;
                case DISABLED -> NamedTextColor.YELLOW;
                default -> NamedTextColor.GRAY;
            };
            sender.sendMessage(Component.text(" - ", NamedTextColor.DARK_GRAY)
                .append(Component.text(c.id(), color))
                .append(Component.text(" v" + c.manifest().version() + " [" + c.state() + "]", NamedTextColor.GRAY))
                .append(c.failureCause().map(err -> Component.text(" -> " + err.getMessage(), NamedTextColor.RED)).orElse(Component.empty())));
        }
        return true;
    }

    private boolean handleInfo(final CommandSender sender, final MioEngine engine, final String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("用法: /mio info <pluginId>", NamedTextColor.RED));
            return true;
        }
        final Optional<MioPluginContainer> opt = engine.getPlugin(args[1]);
        if (opt.isEmpty()) {
            sender.sendMessage(Component.text("未找到澪式插件: " + args[1], NamedTextColor.RED));
            return true;
        }
        final MioPluginContainer c = opt.get();
        sender.sendMessage(Component.text("=== Mio Plugin: " + c.manifest().name() + " (" + c.id() + ") ===", NamedTextColor.AQUA));
        sender.sendMessage(Component.text("版本: " + c.manifest().version() + " | 目标 MC: " + c.manifest().mcVersion() + " | 状态: " + c.state(), NamedTextColor.WHITE));
        sender.sendMessage(Component.text("入口类: " + c.manifest().entrypoint(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("作者: " + String.join(", ", c.manifest().authors()), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("导出共享包: " + c.exportedPackages(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("声明转换器: " + c.manifest().transformers(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("AccessWidener: " + c.manifest().accessWideners() + " | @MioMixin: " + c.manifest().mixins(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("热重载支持: " + c.manifest().hotReloadable() + " | 启用耗时: " + c.lastEnableDurationMs() + "ms", NamedTextColor.GRAY));
        return true;
    }

    private boolean handleAgent(final CommandSender sender, final MioEngine engine) {
        final MioAgentStatus status = engine.getAgentStatus();
        sender.sendMessage(Component.text("=== LengPer Pre-Main JVM Agent 状态 ===", NamedTextColor.AQUA));
        sender.sendMessage(Component.text(
            "挂载状态: " + (status.attached() ? "已挂载 (v" + status.agentVersion() + ")" : "未挂载（启动时添加 -javaagent:lengper-agent.jar 即可开启 NMS 级字节码织入）"),
            status.attached() ? NamedTextColor.GREEN : NamedTextColor.YELLOW
        ));
        sender.sendMessage(Component.text(
            "AccessWidener 规则: " + status.accessWidenerRules()
                + " | @MioMixin 织入规则: " + status.declarativeMixinRules()
                + " | 已增强目标类数: " + status.transformedClassCount(),
            NamedTextColor.WHITE
        ));
        if (!status.transformedClassesSample().isEmpty()) {
            sender.sendMessage(Component.text("已织入类样例: " + status.transformedClassesSample(), NamedTextColor.GRAY));
        }
        return true;
    }

    private boolean handleDataPacks(final CommandSender sender) {
        final List<String> mounted = LengPerVirtualDataPackMount.getMountedPackIds();
        sender.sendMessage(Component.text("=== LengPer 26.2 虚拟数据包 (" + mounted.size() + ") ===", NamedTextColor.AQUA));
        if (mounted.isEmpty()) {
            sender.sendMessage(Component.text("  (当前未发现携带 data/ 目录的 .mio.jar 插件)", NamedTextColor.GRAY));
        } else {
            for (final String packId : mounted) {
                sender.sendMessage(Component.text(" - " + packId, NamedTextColor.GREEN));
            }
        }
        return true;
    }

    private boolean handleSnapshot(final CommandSender sender, final MioEngine engine) {
        final MioRegistrySnapshot snap = engine.createRegistrySnapshot();
        final String json = engine.createRegistrySnapshotJson();
        sender.sendMessage(Component.text("=== LengPer 客户端同步快照 (lengper:registry_sync) ===", NamedTextColor.AQUA));
        sender.sendMessage(Component.text(
            "Items=" + snap.items().size()
                + " | Blocks=" + snap.blocks().size()
                + " | Entities=" + snap.entities().size()
                + " | Enchants=" + snap.enchantments().size()
                + " | Components=" + snap.dataComponents().size()
                + " | Channels=" + snap.networkChannels().size()
                + " | DataPacks=" + snap.virtualDataPacks().size()
                + " | JSON字节=" + json.length(),
            NamedTextColor.WHITE
        ));
        return true;
    }

    private boolean handleClients(final CommandSender sender, final MioEngine engine) {
        if (!(engine instanceof LengPerMioEngine rt)) {
            sender.sendMessage(Component.text("当前引擎不支持客户端同步状态查询。", NamedTextColor.RED));
            return true;
        }
        final var clients = rt.getClientSyncCoordinator().getConnectedClients();
        final var manifest = rt.getAssetManifest();
        sender.sendMessage(Component.text(
            "=== LengPer 26.2 在线专属客户端 (" + clients.size() + ") | 资产流包: " + manifest.bundles().size() + " ===",
            NamedTextColor.AQUA
        ));
        if (clients.isEmpty()) {
            sender.sendMessage(Component.text("  (当前无在线 LengPer 客户端会话)", NamedTextColor.GRAY));
        } else {
            for (final MioServerClientSyncCoordinator.ConnectedClientInfo info : clients) {
                sender.sendMessage(Component.text(
                    " - " + info.playerName()
                        + " [" + (info.authenticated() ? "已鉴权 v" + info.clientVersion() : "握手中...") + "]"
                        + " | CPU=" + info.cpuCores() + "核 (多核并行=" + info.multiCoreEnabled() + ", workers=" + info.workerThreads() + ")"
                        + " | 缓存命中=" + info.cacheHitBundles() + " 下发=" + info.streamedBundles() + " (" + info.streamedBytes() + " B)",
                    info.authenticated() ? NamedTextColor.GREEN : NamedTextColor.YELLOW
                ));
            }
        }
        return true;
    }

    private boolean handleRegistry(final CommandSender sender, final MioEngine engine, final String[] args) {
        final String type = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "summary";
        switch (type) {
            case "items" -> {
                sender.sendMessage(Component.text("=== Mio Custom Items (" + engine.getRegistries().items().size() + ") ===", NamedTextColor.GOLD));
                engine.getRegistries().items().entries().forEach((k, v) ->
                    sender.sendMessage(Component.text(" - " + k + " (" + v.displayName() + ", base=" + v.baseMaterial() + ")", NamedTextColor.WHITE)));
            }
            case "blocks" -> {
                sender.sendMessage(Component.text("=== Mio Custom Blocks (" + engine.getRegistries().blocks().size() + ") ===", NamedTextColor.GOLD));
                engine.getRegistries().blocks().entries().forEach((k, v) ->
                    sender.sendMessage(Component.text(" - " + k + " (" + v.displayName() + ", tickInterval=" + v.tickInterval() + ")", NamedTextColor.WHITE)));
            }
            case "entities" -> {
                sender.sendMessage(Component.text("=== Mio Custom Entities (" + engine.getRegistries().entities().size() + ") ===", NamedTextColor.GOLD));
                engine.getRegistries().entities().entries().forEach((k, v) ->
                    sender.sendMessage(Component.text(" - " + k + " (base=" + v.baseEntityType() + ", hp=" + v.maxHealth() + ")", NamedTextColor.WHITE)));
            }
            case "recipes" -> {
                sender.sendMessage(Component.text("=== Mio Custom Recipes (" + engine.getRegistries().recipes().size() + ") ===", NamedTextColor.GOLD));
                engine.getRegistries().recipes().entries().forEach((k, v) ->
                    sender.sendMessage(Component.text(" - " + k + " [" + v.type() + "] -> " + v.resultItem() + " x" + v.resultAmount(), NamedTextColor.WHITE)));
            }
            case "channels" -> {
                sender.sendMessage(Component.text("=== Mio Network Channels (" + engine.getNetwork().getChannels().size() + ") ===", NamedTextColor.GOLD));
                engine.getNetwork().getChannels().forEach(ch ->
                    sender.sendMessage(Component.text(" - " + ch.id() + " (owner=" + ch.ownerPluginId() + ")", NamedTextColor.WHITE)));
            }
            case "transformers" -> {
                sender.sendMessage(Component.text("=== Mio Bytecode Transformers (" + engine.getTransformers().getTransformers().size() + ") ===", NamedTextColor.GOLD));
                engine.getTransformers().getTransformers().forEach(t ->
                    sender.sendMessage(Component.text(" - " + t.id() + " targets=" + t.targetClasses(), NamedTextColor.WHITE)));
                sender.sendMessage(Component.text("已审计转换次数: " + engine.getTransformers().getAuditLog().size(), NamedTextColor.GRAY));
            }
            default -> {
                sender.sendMessage(Component.text("=== LengPer Mio Registry Summary ===", NamedTextColor.AQUA));
                sender.sendMessage(Component.text(
                    "Items=" + engine.getRegistries().items().size()
                        + " | Blocks=" + engine.getRegistries().blocks().size()
                        + " | Entities=" + engine.getRegistries().entities().size()
                        + " | Recipes=" + engine.getRegistries().recipes().size()
                        + " | Channels=" + engine.getNetwork().getChannels().size()
                        + " | Transformers=" + engine.getTransformers().getTransformers().size(),
                    NamedTextColor.WHITE
                ));
            }
        }
        return true;
    }

    private boolean handleGive(final CommandSender sender, final MioEngine engine, final String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Component.text("用法: /mio give <玩家> <namespace:item> [数量]", NamedTextColor.RED));
            return true;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Component.text("玩家不在线: " + args[1], NamedTextColor.RED));
            return true;
        }
        final MioKey itemKey;
        try {
            itemKey = MioKey.parse(args[2]);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(Component.text("无效物品 ID: " + args[2], NamedTextColor.RED));
            return true;
        }
        final int amount = args.length >= 4 ? Math.max(1, Integer.parseInt(args[3])) : 1;
        final Optional<Object> created = engine.getInterop().createNativeItemStack(itemKey, amount);
        if (created.isEmpty() || !(created.get() instanceof ItemStack stack)) {
            sender.sendMessage(Component.text("未注册的澪式物品: " + itemKey, NamedTextColor.RED));
            return true;
        }
        target.getInventory().addItem(stack);
        sender.sendMessage(Component.text("已给予 " + target.getName() + " 澪式物品 " + itemKey + " x" + amount, NamedTextColor.GREEN));
        return true;
    }

    private boolean handleReload(final CommandSender sender, final MioEngine engine, final String[] args) {
        final MioReloadResult result = args.length >= 2 ? engine.reloadPlugin(args[1]) : engine.reloadAll();
        sender.sendMessage(Component.text(
            "澪式插件重载完成 (" + result.durationMs() + "ms): 成功=" + result.reloadedPlugins()
                + ", 跳过=" + result.skippedPlugins()
                + ", 失败=" + result.failedPlugins(),
            result.isSuccess() ? NamedTextColor.GREEN : NamedTextColor.YELLOW
        ));
        return true;
    }

    private boolean handleToggle(final CommandSender sender, final MioEngine engine, final String[] args, final boolean enable) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("用法: /mio " + (enable ? "enable" : "disable") + " <pluginId>", NamedTextColor.RED));
            return true;
        }
        final boolean ok = enable ? engine.enablePlugin(args[1]) : engine.disablePlugin(args[1]);
        sender.sendMessage(Component.text(
            (ok ? "已" : "无法") + (enable ? "启用" : "禁用") + "澪式插件: " + args[1],
            ok ? NamedTextColor.GREEN : NamedTextColor.RED
        ));
        return true;
    }

    private boolean handleInterop(final CommandSender sender, final MioEngine engine) {
        final MioCompatibilityReport report = engine.getInterop().generateCompatibilityReport();
        sender.sendMessage(Component.text("=== LengPer 26.2 插件+澪式插件+模组协议并和运行报告 ===", NamedTextColor.AQUA));
        sender.sendMessage(Component.text("核心: " + report.coreName() + " (固定 MC " + report.minecraftVersion() + ")", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("已启用澪式插件 (" + report.enabledMioPlugins().size() + "): " + report.enabledMioPlugins(), NamedTextColor.GREEN));
        sender.sendMessage(Component.text("运行中 Bukkit/Paper 插件 (" + report.activeBukkitPlugins().size() + "): " + report.activeBukkitPlugins(), NamedTextColor.GREEN));
        sender.sendMessage(Component.text("活跃协议命名空间: " + report.activeProtocolNamespaces(), NamedTextColor.YELLOW));
        sender.sendMessage(Component.text(
            "注册内容: Items=" + report.registeredItems()
                + ", Blocks=" + report.registeredBlocks()
                + ", Entities=" + report.registeredEntities()
                + ", Recipes=" + report.registeredRecipes()
                + ", Channels=" + report.registeredChannels()
                + ", Transformers=" + report.registeredTransformers(),
            NamedTextColor.WHITE
        ));
        if (!report.warnings().isEmpty()) {
            sender.sendMessage(Component.text("警告 (" + report.warnings().size() + "): " + report.warnings(), NamedTextColor.RED));
        } else {
            sender.sendMessage(Component.text("兼容状态: 无冲突，全部子系统正常运行。", NamedTextColor.GREEN));
        }
        return true;
    }

    private boolean handleVersion(final CommandSender sender, final MioEngine engine) {
        sender.sendMessage(Component.text(
            "LengPer Server Core | Pinned Minecraft " + MioVersionGuard.PINNED_MC_VERSION
                + " | Leaf 26.2 Base | Self-Developed Mio Engine API v" + engine.getMioApiVersion(),
            NamedTextColor.AQUA
        ));
        return true;
    }

    private void sendHelp(final CommandSender sender, final String label) {
        sender.sendMessage(Component.text("=== LengPer 26.2 / 澪式插件管理命令 ===", NamedTextColor.AQUA));
        sender.sendMessage(Component.text("/" + label + " list - 查看已加载的澪式插件列表", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " info <id> - 查看澪式插件详情", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " registry [items|blocks|entities|recipes|channels|transformers]", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " agent - 查看 Pre-Main JVM Agent (AccessWidener / @MioMixin) 状态", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " datapacks - 查看已自动挂载的 .mio.jar 虚拟数据包", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " snapshot - 查看客户端同步注册表快照 (lengper:registry_sync)", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " clients - 查看在线 LengPer 专属客户端多核与资产同步状态", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " give <player> <namespace:item> [amount] - 给予澪式自定义物品", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " reload [id] - 热重载指定或全部澪式插件", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " enable|disable <id> - 动态启停澪式插件", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " interop - 生成插件+澪式插件+模组协议并和运行报告", NamedTextColor.WHITE));
        sender.sendMessage(Component.text("/" + label + " version - 查看 LengPer 26.2 核心版本", NamedTextColor.WHITE));
    }

    private static List<String> filterPrefix(final List<String> options, final String prefix) {
        final String lower = prefix.toLowerCase(Locale.ROOT);
        final List<String> matched = new ArrayList<>();
        for (final String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(lower)) {
                matched.add(opt);
            }
        }
        return matched;
    }
}
