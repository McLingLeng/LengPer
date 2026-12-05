package org.lengper.mio.api.mixin;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式调用点重定向注解：将目标方法内对指定方法（{@link #targetOwner()}.{@link #targetName()}）的调用，
 * 重定向至当前 {@code public static} 替代方法（签名需与原调用的栈参数及返回类型一致；若原调用为实例方法，首参为接收者对象）。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface MioRedirect {

    /** 宿主目标方法名 */
    String method();

    /** 可选：宿主方法描述符；留空匹配全部重载 */
    String descriptor() default "";

    /** 被重定向调用的目标类（支持点分隔或斜杠分隔，如 {@code net.minecraft.world.level.Level}） */
    String targetOwner();

    /** 被重定向调用的方法名 */
    String targetName();

    /** 可选：被重定向调用的方法描述符；留空匹配全部重载 */
    String targetDescriptor() default "";

    int priority() default 1000;
}
