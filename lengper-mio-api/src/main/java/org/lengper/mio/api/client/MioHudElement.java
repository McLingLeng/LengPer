package org.lengper.mio.api.client;

import java.util.Objects;

/**
 * 声明式客户端 HUD 单个可视组件定义（零客户端脚本执行，100% 安全沙箱渲染）。
 */
public record MioHudElement(
    String elementId,
    ElementType type,
    Anchor anchor,
    int offsetX,
    int offsetY,
    int width,
    int height,
    String label,
    String valueKey,
    String maxKey,
    int argbColor,
    int backgroundArgb,
    String iconItemId
) {
    public enum ElementType {
        BAR,
        TEXT,
        ICON,
        PANEL
    }

    public enum Anchor {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT,
        BOTTOM_CENTER,
        CENTER
    }

    public MioHudElement {
        Objects.requireNonNull(elementId, "elementId cannot be null");
        Objects.requireNonNull(type, "type cannot be null");
        Objects.requireNonNull(anchor, "anchor cannot be null");
        label = label == null ? "" : label;
        valueKey = valueKey == null ? "" : valueKey;
        maxKey = maxKey == null ? "" : maxKey;
        iconItemId = iconItemId == null ? "" : iconItemId;
    }

    public static MioHudElement progressBar(
        final String elementId,
        final Anchor anchor,
        final int offsetX,
        final int offsetY,
        final int width,
        final int height,
        final String label,
        final String valueKey,
        final String maxKey,
        final int barColorArgb
    ) {
        return new MioHudElement(
            elementId, ElementType.BAR, anchor, offsetX, offsetY, width, height,
            label, valueKey, maxKey, barColorArgb, 0xAA10141C, ""
        );
    }

    public static MioHudElement text(
        final String elementId,
        final Anchor anchor,
        final int offsetX,
        final int offsetY,
        final String label,
        final String valueKey,
        final int textColorArgb
    ) {
        return new MioHudElement(
            elementId, ElementType.TEXT, anchor, offsetX, offsetY, 0, 10,
            label, valueKey, "", textColorArgb, 0x00000000, ""
        );
    }

    public static MioHudElement icon(
        final String elementId,
        final Anchor anchor,
        final int offsetX,
        final int offsetY,
        final String iconItemId
    ) {
        return new MioHudElement(
            elementId, ElementType.ICON, anchor, offsetX, offsetY, 16, 16,
            "", "", "", 0xFFFFFFFF, 0x00000000, iconItemId
        );
    }
}
