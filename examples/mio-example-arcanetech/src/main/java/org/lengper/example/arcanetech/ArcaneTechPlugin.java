package org.lengper.example.arcanetech;

import org.lengper.example.arcanetech.api.ArcaneEnergyService;
import org.lengper.mio.api.MioContentContext;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioPlugin;
import org.lengper.mio.api.MioPluginContext;
import org.lengper.mio.api.capability.MioCapability;
import org.lengper.mio.api.capability.MioCapabilityProvider;
import org.lengper.mio.api.capability.MioDirection;
import org.lengper.mio.api.capability.SimpleMioEnergyStorage;
import org.lengper.mio.api.client.MioClientPredictionSpec;
import org.lengper.mio.api.client.MioHudDefinition;
import org.lengper.mio.api.client.MioHudElement;
import org.lengper.mio.api.client.MioKeybindDefinition;
import org.lengper.mio.api.client.MioVisualFxSpec;
import org.lengper.mio.api.event.MioSubscribe;
import org.lengper.mio.api.event.builtin.MioPlayerJoinEvent;
import org.lengper.mio.api.gui.MioGuiDefinition;
import org.lengper.mio.api.gui.MioGuiSlot;
import org.lengper.mio.api.registry.MioBlockBehavior;
import org.lengper.mio.api.registry.MioBlockContext;
import org.lengper.mio.api.registry.MioBlockDefinition;
import org.lengper.mio.api.registry.MioDataComponentType;
import org.lengper.mio.api.registry.MioEnchantmentDefinition;
import org.lengper.mio.api.registry.MioEntityDefinition;
import org.lengper.mio.api.registry.MioItemBehavior;
import org.lengper.mio.api.registry.MioItemContext;
import org.lengper.mio.api.registry.MioItemDefinition;
import org.lengper.mio.api.registry.MioRecipeDefinition;
import org.lengper.mio.api.service.MioServicePriority;
import org.lengper.mio.api.sync.MioAgentStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LengPer 26.2 官方示例澪式插件：「奥术科技」（ArcaneTech）。
 */
public final class ArcaneTechPlugin implements MioPlugin, ArcaneEnergyService {

    public static final MioKey ITEM_AETHER_BLADE = MioKey.of("arcanetech", "aether_blade");
    public static final MioKey BLOCK_MANA_REACTOR = MioKey.of("arcanetech", "mana_reactor");
    public static final MioKey ENTITY_ARCANE_SENTINEL = MioKey.of("arcanetech", "arcane_sentinel");
    public static final MioKey RECIPE_AETHER_BLADE = MioKey.of("arcanetech", "aether_blade_craft");
    public static final MioKey ENCHANT_SOUL_SURGE = MioKey.of("arcanetech", "soul_surge");
    public static final MioKey COMPONENT_MANA_CHARGE = MioKey.of("arcanetech", "mana_charge");
    public static final MioKey CHANNEL_HUD_SYNC = MioKey.of("arcanetech", "hud_sync");
    public static final MioKey GUI_REACTOR_PANEL = MioKey.of("arcanetech", "reactor_panel");
    public static final MioKey HUD_MANA_BAR = MioKey.of("arcanetech", "mana_hud");
    public static final MioKey KEYBIND_ARCANE_BURST = MioKey.of("arcanetech", "arcane_burst");
    public static final MioKey FX_ARCANE_PULSE = MioKey.of("arcanetech", "arcane_pulse_fx");

    private final Map<UUID, Integer> playerMana = new ConcurrentHashMap<>();
    private final AtomicInteger activeReactors = new AtomicInteger();
    private volatile MioPluginContext pluginContext;

    @Override
    public void onRegisterContent(final MioContentContext ctx) {
        // 1. 注册自定义物品：以太之刃（右键消耗魔力释放奥术冲击）
        ctx.registerItem(MioItemDefinition.builder(ITEM_AETHER_BLADE)
            .displayName("§b以太之刃 (Aether Blade)")
            .baseMaterial("DIAMOND_SWORD")
            .customModelData(262001)
            .maxStackSize(1)
            .lore(
                "§7LengPer 26.2 澪式自定义武器",
                "§e右键释放奥术脉冲（消耗 10 魔力）"
            )
            .behavior(new MioItemBehavior() {
                @Override
                public boolean onUse(final MioItemContext itemCtx) {
                    final UUID uid = itemCtx.player().uniqueId();
                    if (consumePlayerMana(uid, 10)) {
                        final int power = getComputedSpellPower();
                        itemCtx.player().sendActionBar("§b✦ 以太脉冲已释放！威力=" + power + " | 剩余魔力=" + getPlayerMana(uid));
                        itemCtx.player().sendCustomPayload(CHANNEL_HUD_SYNC, ("mana:" + getPlayerMana(uid)).getBytes());
                        return true;
                    }
                    itemCtx.player().sendActionBar("§c魔力不足（需要 10，当前 " + getPlayerMana(uid) + "）");
                    return true;
                }
            })
            .build());

        // 2. 注册可 Tick 的自定义方块（BlockEntity）：奥术魔力反应堆（支持 Chunk PDC 持久化、防活塞推动、ENERGY Capability 与机器 GUI）
        ctx.registerBlock(MioBlockDefinition.builder(BLOCK_MANA_REACTOR)
            .displayName("§d奥术魔力反应堆")
            .baseBlockMaterial("AMETHYST_BLOCK")
            .hardness(3.5f)
            .blastResistance(1200.0f)
            .tickInterval(20) // 每 20 tick (1 秒) 产出魔力
            .immovable(true)
            .dropItemId(ITEM_AETHER_BLADE)
            .capabilityProvider(new MioCapabilityProvider() {
                @Override
                public <T> Optional<T> getCapability(final MioCapability<T> cap, final MioDirection side, final Map<String, Object> data) {
                    if (cap.equals(MioCapability.ENERGY)) {
                        return Optional.of(cap.type().cast(SimpleMioEnergyStorage.backedBy(data, "storedMana", 1000L, 100L, 100L)));
                    }
                    return Optional.empty();
                }
            })
            .behavior(new MioBlockBehavior() {
                @Override
                public void onPlace(final MioBlockContext blockCtx) {
                    blockCtx.blockEntityData().putIfAbsent("storedMana", 0L);
                    activeReactors.incrementAndGet();
                    blockCtx.actor().ifPresent(p -> p.sendMessage("§d[ArcaneTech] 奥术魔力反应堆已启动（Chunk PDC 自动持久化）！"));
                }

                @Override
                public void onTick(final MioBlockContext blockCtx) {
                    SimpleMioEnergyStorage.backedBy(blockCtx.blockEntityData(), "storedMana", 1000L, 100L, 100L)
                        .receiveEnergy(5L, false);
                }

                @Override
                public boolean onInteract(final MioBlockContext blockCtx) {
                    final SimpleMioEnergyStorage storage = SimpleMioEnergyStorage.backedBy(
                        blockCtx.blockEntityData(), "storedMana", 1000L, 100L, 100L
                    );
                    blockCtx.actor().ifPresent(player -> {
                        if (pluginContext != null) {
                            final MioGuiDefinition panel = MioGuiDefinition.builder(GUI_REACTOR_PANEL)
                                .title("§d奥术魔力反应堆 §8[LengPer GUI]")
                                .rows(3)
                                .refreshIntervalTicks(10)
                                .slot(11, MioGuiSlot.display("AMETHYST_SHARD", "§e反应堆魔力储量",
                                    List.of("§7储量: §b" + storage.getEnergyStored() + " / " + storage.getMaxEnergyStored() + " AE")))
                                .slot(15, MioGuiSlot.button("NETHER_STAR", "§a提取 50 魔力",
                                    List.of("§7点击将反应堆能量充入个人魔力池"), click -> {
                                        final long taken = storage.extractEnergy(50L, false);
                                        if (taken > 0) {
                                            final int total = addPlayerMana(click.player().uniqueId(), (int) taken);
                                            click.player().sendMessage("§b[ArcaneTech] 已吸收 " + taken + " 魔力（当前总魔力: " + total + "）");
                                        } else {
                                            click.player().sendMessage("§7[ArcaneTech] 反应堆正在蓄能中...");
                                        }
                                        click.session().setSlot(11, MioGuiSlot.display("AMETHYST_SHARD", "§e反应堆魔力储量",
                                            List.of("§7储量: §b" + storage.getEnergyStored() + " / " + storage.getMaxEnergyStored() + " AE")));
                                    }))
                                .onTick(session -> session.setSlot(11, MioGuiSlot.display("AMETHYST_SHARD", "§e反应堆魔力储量",
                                    List.of("§7储量: §b" + storage.getEnergyStored() + " / " + storage.getMaxEnergyStored() + " AE"))))
                                .build();
                            if (pluginContext.engine().getGuiManager().openGui(player, panel, Map.of()).isPresent()) {
                                return;
                            }
                        }
                        final long stored = storage.getEnergyStored();
                        if (stored > 0) {
                            storage.extractEnergy(stored, false);
                            final int total = addPlayerMana(player.uniqueId(), (int) stored);
                            player.sendMessage("§b[ArcaneTech] 已从反应堆吸收 " + stored + " 魔力（当前总魔力: " + total + "）");
                        } else {
                            player.sendMessage("§7[ArcaneTech] 反应堆正在蓄能中...");
                        }
                    });
                    return true;
                }

                @Override
                public void onBreak(final MioBlockContext blockCtx) {
                    activeReactors.updateAndGet(v -> Math.max(0, v - 1));
                }
            })
            .build());

        // 3. 注册自定义实体：奥术哨兵
        ctx.registerEntity(MioEntityDefinition.builder(ENTITY_ARCANE_SENTINEL)
            .displayName("§5奥术哨兵")
            .baseEntityType("IRON_GOLEM")
            .maxHealth(120.0)
            .movementSpeed(0.32)
            .attackDamage(14.0)
            .tickInterval(40)
            .tag("arcanetech_sentinel")
            .build());

        // 4. 注册自定义有序合成配方（自动注入 Minecraft 26.2 原版合成系统）
        ctx.registerRecipe(MioRecipeDefinition.shaped(
            RECIPE_AETHER_BLADE,
            ITEM_AETHER_BLADE,
            1,
            List.of(" A ", " A ", " S "),
            Map.of(
                'A', MioKey.minecraft("amethyst_shard"),
                'S', MioKey.minecraft("blaze_rod")
            )
        ));

        // 5. 注册自定义附魔与数据组件
        ctx.registerEnchantment(new MioEnchantmentDefinition(
            ENCHANT_SOUL_SURGE, "灵魂涌动", 5, 15, java.util.Set.of("weapon", "arcanetech"), java.util.Set.of()
        ));
        ctx.registerDataComponent(MioDataComponentType.intComponent(COMPONENT_MANA_CHARGE));

        // 6. 注册客户端模组/HUD 同步网络通道
        ctx.registerChannel(CHANNEL_HUD_SYNC, packet -> {
            if ("ping".equals(packet.payloadAsUtf8())) {
                packet.replyUtf8("pong:" + getPlayerMana(packet.player().uniqueId()) + ":" + getComputedSpellPower());
            }
        });

        // 7. 注册 LengPer 专属客户端声明式玩法（进服自动同步：HUD 魔力条、自定义 R 键技能与本地物理预测）
        final var clientGameplay = ctx.engine().getClientGameplayRegistry();
        clientGameplay.registerHud("arcanetech", MioHudDefinition.builder(HUD_MANA_BAR)
            .title("奥术魔力")
            .visibleByDefault(true)
            .addElement(MioHudElement.progressBar(
                "mana_bar", MioHudElement.Anchor.BOTTOM_CENTER, -91, -54, 182, 6,
                "奥术魔力", "mana", "maxMana", 0xFF38E8FF
            ))
            .addElement(MioHudElement.text(
                "spell_power", MioHudElement.Anchor.BOTTOM_CENTER, -91, -66,
                "法术威力", "spellPower", 0xFFD0A8FF
            ))
            .build());

        clientGameplay.registerKeybind("arcanetech", new MioKeybindDefinition(
            KEYBIND_ARCANE_BURST,
            "释放奥术脉冲",
            "ArcaneTech",
            82, // GLFW_KEY_R
            20,
            player -> {
                final int mana = addPlayerMana(player.uniqueId(), 15);
                player.sendActionBar("§b✦ [R] 奥术脉冲共鸣！当前魔力=" + mana);
                clientGameplay.pushHudDelta(player, HUD_MANA_BAR, Map.of(
                    "mana", mana,
                    "maxMana", 500,
                    "spellPower", getComputedSpellPower()
                ));
                clientGameplay.emitVisualFx(player, new MioVisualFxSpec(
                    FX_ARCANE_PULSE, "minecraft:end_rod", 48, 1.8f, 0.25f, 0x38E8FF,
                    "minecraft:block.amethyst_block.chime", 1.0f, 1.3f
                ), 0.0, 0.0, 0.0);
            }
        ));

        clientGameplay.registerPrediction("arcanetech", MioClientPredictionSpec.customWeapon(ITEM_AETHER_BLADE, 0.65f));
        clientGameplay.registerPrediction("arcanetech", MioClientPredictionSpec.customBlock(BLOCK_MANA_REACTOR, 0.75f, 0xC070FF));
    }

    @Override
    public void onEnable(final MioPluginContext ctx) {
        this.pluginContext = ctx;
        // 暴露共享服务到 MioServiceBus（自动包裹热重载透明代理并桥接至 Bukkit ServicesManager！）
        ctx.engine().getServices().register(ctx.container().id(), ArcaneEnergyService.class, this, MioServicePriority.HIGH);
        ctx.engine().getEventBus().registerListeners(ctx.container().id(), this);
        final MioAgentStatus agent = ctx.engine().getAgentStatus();
        ctx.logger().info("ArcaneTech Mio Plugin enabled on LengPer 26.2! SpellPower(ASM-transformed)={}, PreMainAgent={}",
            getComputedSpellPower(), agent.attached() ? "ATTACHED" : "DETACHED");
    }

    @MioSubscribe
    public void onPlayerJoin(final MioPlayerJoinEvent event) {
        final int mana = playerMana.computeIfAbsent(event.player().uniqueId(), k -> 50);
        event.player().sendMessage("§b[LengPer · ArcaneTech] 欢迎来到 Minecraft 26.2！初始奥术魔力: " + mana);
    }

    @Override
    public int getPlayerMana(final UUID playerId) {
        return playerMana.getOrDefault(playerId, 0);
    }

    @Override
    public int addPlayerMana(final UUID playerId, final int delta) {
        return playerMana.merge(playerId, delta, Integer::sum);
    }

    @Override
    public boolean consumePlayerMana(final UUID playerId, final int cost) {
        final int current = getPlayerMana(playerId);
        if (current < cost) {
            return false;
        }
        playerMana.put(playerId, current - cost);
        return true;
    }

    @Override
    public int getActiveReactorCount() {
        return activeReactors.get();
    }

    @Override
    public int getComputedSpellPower() {
        return ArcaneFormula.baseSpellPower();
    }
}
