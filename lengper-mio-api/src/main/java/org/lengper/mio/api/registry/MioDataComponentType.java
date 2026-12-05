package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

import java.util.Objects;
import java.util.function.Function;

/**
 * 澪式自定义数据组件定义（类 Minecraft 26.x DataComponent 持久化数据结构）。
 */
public record MioDataComponentType<T>(
    MioKey id,
    Class<T> valueType,
    Function<T, String> serializer,
    Function<String, T> deserializer
) {
    public MioDataComponentType {
        Objects.requireNonNull(id, "component id cannot be null");
        Objects.requireNonNull(valueType, "valueType cannot be null");
        Objects.requireNonNull(serializer, "serializer cannot be null");
        Objects.requireNonNull(deserializer, "deserializer cannot be null");
    }

    public static MioDataComponentType<String> stringComponent(final MioKey id) {
        return new MioDataComponentType<>(id, String.class, Function.identity(), Function.identity());
    }

    public static MioDataComponentType<Integer> intComponent(final MioKey id) {
        return new MioDataComponentType<>(id, Integer.class, String::valueOf, Integer::parseInt);
    }
}
