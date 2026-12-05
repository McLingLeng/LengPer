package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;

import java.util.List;
import java.util.Objects;

/**
 * 自由排版声明式客户端 Screen UI 定义（用于科技树、ME 终端、多方块控制器等复杂界面）。
 */
public record MioScreenDefinition(
    MioKey screenId,
    String title,
    int width,
    int height,
    List<MioScreenWidget> widgets
) {
    public MioScreenDefinition {
        Objects.requireNonNull(screenId, "screenId");
        Objects.requireNonNull(title, "title");
        widgets = List.copyOf(widgets == null ? List.of() : widgets);
    }
}
