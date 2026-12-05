package org.lengper.mio.api.gui;

import org.lengper.mio.api.MioKey;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 声明式机器/插件容器界面槽位定义。
 */
public record MioGuiSlot(
    String material,
    Optional<MioKey> customItemId,
    String displayName,
    List<String> lore,
    int amount,
    int customModelData,
    boolean allowTake,
    boolean allowPlace,
    Consumer<MioGuiClickContext> onClick
) {
    public MioGuiSlot {
        material = (material == null || material.isBlank()) ? "GRAY_STAINED_GLASS_PANE" : material;
        customItemId = customItemId == null ? Optional.empty() : customItemId;
        displayName = displayName == null ? "" : displayName;
        lore = lore == null ? List.of() : List.copyOf(lore);
        amount = Math.max(1, Math.min(99, amount));
        onClick = onClick == null ? ctx -> {} : onClick;
    }

    public static MioGuiSlot button(
        final String material,
        final String displayName,
        final List<String> lore,
        final Consumer<MioGuiClickContext> onClick
    ) {
        return new MioGuiSlot(material, Optional.empty(), displayName, lore, 1, 0, false, false, onClick);
    }

    public static MioGuiSlot customItemButton(
        final MioKey itemId,
        final int amount,
        final Consumer<MioGuiClickContext> onClick
    ) {
        Objects.requireNonNull(itemId, "itemId cannot be null");
        return new MioGuiSlot("PAPER", Optional.of(itemId), "", List.of(), amount, 0, false, false, onClick);
    }

    public static MioGuiSlot display(final String material, final String displayName, final List<String> lore) {
        return new MioGuiSlot(material, Optional.empty(), displayName, lore, 1, 0, false, false, ctx -> {});
    }

    public static MioGuiSlot filler(final String material) {
        return new MioGuiSlot(material, Optional.empty(), " ", List.of(), 1, 0, false, false, ctx -> {});
    }
}
