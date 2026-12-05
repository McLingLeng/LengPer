package org.lengper.mio.api.gui;

import org.lengper.mio.api.MioKey;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 声明式机器/菜单容器 GUI 定义（支持 1~6 行箱子容器、动态槽位刷新、周期进度条 Tick 更新）。
 */
public final class MioGuiDefinition {

    private final MioKey id;
    private final String title;
    private final int rows;
    private final int refreshIntervalTicks;
    private final Map<Integer, MioGuiSlot> initialSlots;
    private final Consumer<MioGuiSession> onOpen;
    private final Consumer<MioGuiSession> onTick;
    private final Consumer<MioGuiSession> onClose;

    private MioGuiDefinition(final Builder b) {
        this.id = Objects.requireNonNull(b.id, "gui id cannot be null");
        this.title = b.title;
        this.rows = b.rows;
        this.refreshIntervalTicks = b.refreshIntervalTicks;
        this.initialSlots = Collections.unmodifiableMap(new LinkedHashMap<>(b.initialSlots));
        this.onOpen = b.onOpen;
        this.onTick = b.onTick;
        this.onClose = b.onClose;
    }

    public static Builder builder(final MioKey id) {
        return new Builder(id);
    }

    public MioKey id() { return this.id; }
    public String title() { return this.title; }
    public int rows() { return this.rows; }
    public int size() { return this.rows * 9; }
    public int refreshIntervalTicks() { return this.refreshIntervalTicks; }
    public Map<Integer, MioGuiSlot> initialSlots() { return this.initialSlots; }
    public Consumer<MioGuiSession> onOpen() { return this.onOpen; }
    public Consumer<MioGuiSession> onTick() { return this.onTick; }
    public Consumer<MioGuiSession> onClose() { return this.onClose; }

    public static final class Builder {
        private final MioKey id;
        private String title;
        private int rows = 3;
        private int refreshIntervalTicks = 0;
        private final Map<Integer, MioGuiSlot> initialSlots = new LinkedHashMap<>();
        private Consumer<MioGuiSession> onOpen = s -> {};
        private Consumer<MioGuiSession> onTick = s -> {};
        private Consumer<MioGuiSession> onClose = s -> {};

        private Builder(final MioKey id) {
            this.id = Objects.requireNonNull(id);
            this.title = id.asString();
        }

        public Builder title(final String title) {
            this.title = Objects.requireNonNull(title);
            return this;
        }

        public Builder rows(final int rows) {
            if (rows < 1 || rows > 6) throw new IllegalArgumentException("rows must be 1..6");
            this.rows = rows;
            return this;
        }

        public Builder refreshIntervalTicks(final int ticks) {
            this.refreshIntervalTicks = Math.max(0, ticks);
            return this;
        }

        public Builder slot(final int index, final MioGuiSlot slot) {
            this.initialSlots.put(index, Objects.requireNonNull(slot));
            return this;
        }

        public Builder fillBorder(final MioGuiSlot filler) {
            final int total = this.rows * 9;
            for (int i = 0; i < total; i++) {
                final int r = i / 9;
                final int c = i % 9;
                if (r == 0 || r == this.rows - 1 || c == 0 || c == 8) {
                    this.initialSlots.putIfAbsent(i, filler);
                }
            }
            return this;
        }

        public Builder onOpen(final Consumer<MioGuiSession> onOpen) {
            this.onOpen = Objects.requireNonNull(onOpen);
            return this;
        }

        public Builder onTick(final Consumer<MioGuiSession> onTick) {
            this.onTick = Objects.requireNonNull(onTick);
            return this;
        }

        public Builder onClose(final Consumer<MioGuiSession> onClose) {
            this.onClose = Objects.requireNonNull(onClose);
            return this;
        }

        public MioGuiDefinition build() {
            return new MioGuiDefinition(this);
        }
    }
}
