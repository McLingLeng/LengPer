package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * 声明式客户端自定义按键定义（进服自动注入 LengPer 客户端按键绑定，按下时向服务端上报并执行回调）。
 */
public final class MioKeybindDefinition {

    private final MioKey id;
    private final String displayName;
    private final String category;
    /** GLFW 键码（例如 R = 82, G = 71, V = 86, Z = 90） */
    private final int defaultGlfwKey;
    private final int cooldownTicks;
    private final Consumer<MioPlayerRef> onPress;

    public MioKeybindDefinition(
        final MioKey id,
        final String displayName,
        final String category,
        final int defaultGlfwKey,
        final int cooldownTicks,
        final Consumer<MioPlayerRef> onPress
    ) {
        this.id = Objects.requireNonNull(id, "keybind id cannot be null");
        this.displayName = displayName == null ? id.asString() : displayName;
        this.category = category == null ? id.namespace() : category;
        this.defaultGlfwKey = defaultGlfwKey;
        this.cooldownTicks = Math.max(0, cooldownTicks);
        this.onPress = onPress == null ? p -> {} : onPress;
    }

    public MioKey id() { return this.id; }
    public String displayName() { return this.displayName; }
    public String category() { return this.category; }
    public int defaultGlfwKey() { return this.defaultGlfwKey; }
    public int cooldownTicks() { return this.cooldownTicks; }
    public Consumer<MioPlayerRef> onPress() { return this.onPress; }

    public WireDescriptor toWireDescriptor() {
        return new WireDescriptor(this.id.asString(), this.displayName, this.category, this.defaultGlfwKey, this.cooldownTicks);
    }

    public record WireDescriptor(
        String id,
        String displayName,
        String category,
        int defaultGlfwKey,
        int cooldownTicks
    ) {
    }
}
