package org.lengper.example.bukkitbridge;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.lengper.example.arcanetech.api.ArcaneEnergyService;
import org.lengper.mio.api.MioEngine;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.event.MioEventPriority;
import org.lengper.mio.api.event.MioSubscription;
import org.lengper.mio.api.event.builtin.MioCustomItemUseEvent;

import java.util.Optional;

/**
 * 标准 Bukkit / Paper 26.2 插件示例：
 * 演示在 LengPer 26.2 上，传统插件如何与自研「澪式插件」（Mio Plugin）无缝共存、共享服务、监听事件与生成自定义物品。
 */
public final class BukkitMioBridgePlugin extends JavaPlugin {

    private static final MioKey AETHER_BLADE_ID = MioKey.of("arcanetech", "aether_blade");
    private MioSubscription itemUseSubscription;

    @Override
    public void onEnable() {
        // 1. 直接从 Bukkit API 获取 LengPer 自研澪式引擎
        final MioEngine mioEngine = Bukkit.getMioEngine();
        getLogger().info("Connected to LengPer MioEngine v" + mioEngine.getMioApiVersion()
            + " (pinned MC " + mioEngine.getMinecraftVersion() + ")");

        // 2. 从标准 Bukkit ServicesManager 或 MioServiceBus 读取由澪式插件暴露的服务
        final ArcaneEnergyService energyService = Bukkit.getServicesManager().load(ArcaneEnergyService.class);
        if (energyService != null) {
            getLogger().info("Resolved ArcaneEnergyService via Bukkit ServicesManager! SpellPower="
                + energyService.getComputedSpellPower());
        } else {
            getLogger().warning("ArcaneTech Mio plugin is not installed yet; place arcanetech.mio.jar in mio-plugins/.");
        }

        // 3. 在传统 Bukkit 插件中直接订阅澪式插件事件总线
        this.itemUseSubscription = mioEngine.getEventBus().subscribe(
            "bukkit:" + getName(),
            MioCustomItemUseEvent.class,
            MioEventPriority.NORMAL,
            true,
            event -> {
                if (AETHER_BLADE_ID.equals(event.item().id())) {
                    getLogger().fine("Player " + event.context().player().name() + " used Mio item " + AETHER_BLADE_ID);
                }
            }
        );
    }

    @Override
    public void onDisable() {
        if (this.itemUseSubscription != null) {
            this.itemUseSubscription.unsubscribe();
        }
    }

    @Override
    public boolean onCommand(
        final CommandSender sender,
        final Command command,
        final String label,
        final String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("仅玩家可执行此命令。", NamedTextColor.RED));
            return true;
        }
        final MioEngine engine = Bukkit.getMioEngine();
        final Optional<Object> stackOpt = engine.getInterop().createNativeItemStack(AETHER_BLADE_ID, 1);
        if (stackOpt.isEmpty() || !(stackOpt.get() instanceof ItemStack blade)) {
            player.sendMessage(Component.text("未检测到 arcanetech:aether_blade，请确认已加载示例澪式插件。", NamedTextColor.RED));
            return true;
        }
        player.getInventory().addItem(blade);

        engine.getServices().find(ArcaneEnergyService.class).ifPresent(svc -> {
            final int total = svc.addPlayerMana(player.getUniqueId(), 50);
            player.sendMessage(Component.text(
                "[Bukkit<->Mio 互通] 已发放「以太之刃」并补充 50 点魔力（当前魔力: " + total + "，ASM 增强法术威力: "
                    + svc.getComputedSpellPower() + "）",
                NamedTextColor.AQUA
            ));
        });
        return true;
    }
}
