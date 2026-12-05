package org.lengper.mio.api.mixin;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式私有字段访问器：在类加载前配合 AccessWidener 放开目标字段访问权限（并在必要时移除 {@code final} 标志）。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface MioAccessor {

    /** 目标类中的字段名 */
    String field();

    /** 是否为写入器（为 {@code true} 时同时移除目标字段的 {@code ACC_FINAL}） */
    boolean mutable() default false;
}
