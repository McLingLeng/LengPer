package org.lengper.example.arcanetech.api;

import java.util.UUID;

/**
 * 由 {@code arcanetech} 澪式插件导出的跨生态共享服务接口。
 * <p>
 * 既可以被其他澪式插件通过 {@code MioServiceBus#find(ArcaneEnergyService.class)} 调用，
 * 也可以被传统 Bukkit/Paper 插件通过 {@code Bukkit.getServicesManager().load(ArcaneEnergyService.class)} 直接调用！
 */
public interface ArcaneEnergyService {

    int getPlayerMana(UUID playerId);

    int addPlayerMana(UUID playerId, int delta);

    boolean consumePlayerMana(UUID playerId, int cost);

    int getActiveReactorCount();

    int getComputedSpellPower();
}
