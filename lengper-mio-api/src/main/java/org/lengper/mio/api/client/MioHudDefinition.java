package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 声明式客户端 HUD 覆盖层定义：进服自动同步至 LengPer 客户端，服务端只需发轻量 Delta 即可 60+ FPS 流畅更新。
 */
public record MioHudDefinition(
    MioKey id,
    String title,
    boolean visibleByDefault,
    List<MioHudElement> elements
) {
    public MioHudDefinition {
        Objects.requireNonNull(id, "hud id cannot be null");
        title = title == null ? id.asString() : title;
        elements = elements == null ? List.of() : List.copyOf(elements);
    }

    public static Builder builder(final MioKey id) {
        return new Builder(id);
    }

    public static final class Builder {
        private final MioKey id;
        private String title;
        private boolean visibleByDefault = true;
        private final List<MioHudElement> elements = new ArrayList<>();

        private Builder(final MioKey id) {
            this.id = Objects.requireNonNull(id);
            this.title = id.asString();
        }

        public Builder title(final String title) {
            this.title = Objects.requireNonNull(title);
            return this;
        }

        public Builder visibleByDefault(final boolean visible) {
            this.visibleByDefault = visible;
            return this;
        }

        public Builder addElement(final MioHudElement element) {
            this.elements.add(Objects.requireNonNull(element));
            return this;
        }

        public MioHudDefinition build() {
            return new MioHudDefinition(this.id, this.title, this.visibleByDefault, this.elements);
        }
    }
}
