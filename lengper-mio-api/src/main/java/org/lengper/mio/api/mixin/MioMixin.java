package org.lengper.mio.api.mixin;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明一个 LengPer 自研字节码织入类（无需第三方 Mixin 框架）。
 * <p>
 * 由 {@code lengper-agent} 在 JVM {@code premain} 阶段于目标类（含 {@code net.minecraft.*}）首次加载前完成字节码织入。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface MioMixin {

    /**
     * 目标类的全限定名（例如 {@code net.minecraft.server.MinecraftServer}）。
     */
    String[] value();

    /**
     * 织入优先级，数值越小越先执行。
     */
    int priority() default 1000;
}
