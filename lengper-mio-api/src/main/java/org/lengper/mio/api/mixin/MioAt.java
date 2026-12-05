package org.lengper.mio.api.mixin;

/**
 * {@link MioInject} 字节码织入点。
 */
public enum MioAt {
    /** 目标方法入口第一条指令前（支持提前取消并自定义返回值） */
    HEAD,
    /** 目标方法所有正常返回指令（RETURN / IRETURN / ARETURN 等）之前 */
    RETURN,
    /** 同 RETURN，语义别名用于尾插审计或后置修改 */
    TAIL
}
