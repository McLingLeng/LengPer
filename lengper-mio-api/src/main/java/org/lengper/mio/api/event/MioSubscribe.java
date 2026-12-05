package org.lengper.mio.api.event;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注于澪式插件或 Bukkit 桥接监听器方法上，用于自动订阅 {@link MioEvent}。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface MioSubscribe {

    MioEventPriority priority() default MioEventPriority.NORMAL;

    boolean ignoreCancelled() default false;
}
