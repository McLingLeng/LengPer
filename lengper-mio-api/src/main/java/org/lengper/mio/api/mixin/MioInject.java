package org.lengper.mio.api.mixin;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式方法字节码注入注解（由 {@code lengper-agent} 基于 ASM 9.10.1 在类加载前织入）。
 * <p>
 * 被标注的方法必须是 {@code public static void}，参数签名固定为 {@code (MioCallbackInfo ci)}，
 * 多插件注入同一目标方法时按 {@link #priority()} 顺序安全组合，互不踩踏。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface MioInject {

    /** 目标方法名（例如 {@code tickServer}） */
    String method();

    /** 可选：JVM 方法描述符（如 {@code (Ljava/util/function/BooleanSupplier;)V}）；留空则匹配同名所有重载 */
    String descriptor() default "";

    /** 织入位置：入口或返回前 */
    MioAt at() default MioAt.HEAD;

    /** 是否允许通过 {@link MioCallbackInfo#cancel()} / {@link MioCallbackInfo#setReturnValue(Object)} 提前中止原方法 */
    boolean cancellable() default false;

    /** 多个插件注入同一方法时的执行优先级（越小越先执行） */
    int priority() default 1000;
}
