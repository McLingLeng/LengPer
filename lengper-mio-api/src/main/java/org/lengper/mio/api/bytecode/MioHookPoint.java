package org.lengper.mio.api.bytecode;

/**
 * 声明式方法钩子的注入点类型。
 */
public enum MioHookPoint {
    /** 在目标方法体入口处注入 */
    BEFORE_ENTER,
    /** 在目标方法每个正常返回指令前注入 */
    BEFORE_RETURN
}
