package org.lengper.mio.api.client;

import java.util.Objects;

/**
 * 自由排版客户端 Screen UI 控件（超越原版箱子容器，支撑 AE2 搜索框、GT/Mek 流体/气体槽、JEI 滚动网格）。
 */
public record MioScreenWidget(
    String widgetId,
    WidgetType type,
    int x,
    int y,
    int width,
    int height,
    String label,
    String bindingKey,
    int argbColor
) {
    public enum WidgetType {
        PANEL,
        BUTTON,
        TEXT_INPUT,
        SCROLL_GRID,
        FLUID_GAUGE,
        PROGRESS_ARROW,
        LABEL,
        ITEM_SLOT,
        ENERGY_BAR,
        IMAGE,
        CHECKBOX,
        SLIDER,
        TAB_BAR
    }

    public MioScreenWidget {
        Objects.requireNonNull(widgetId, "widgetId");
        Objects.requireNonNull(type, "type");
    }
}
