package org.lengper.mio.api.bytecode;

import java.util.Objects;

/**
 * 高层声明式方法钩子：让澪式插件无需手写原始 ASM 字节码指令即可在目标方法入口或返回前注入静态回调。
 * <p>
 * 回调方法签名必须为 {@code public static void <callbackMethod>(String targetClass, String targetMethod)}。
 */
public record MioMethodHook(
    String id,
    String targetClass,
    String targetMethodName,
    String targetMethodDescriptor,
    MioHookPoint hookPoint,
    String callbackOwnerClass,
    String callbackMethodName,
    int priority
) {
    public MioMethodHook {
        Objects.requireNonNull(id, "id cannot be null");
        Objects.requireNonNull(targetClass, "targetClass cannot be null");
        Objects.requireNonNull(targetMethodName, "targetMethodName cannot be null");
        targetMethodDescriptor = targetMethodDescriptor == null ? "*" : targetMethodDescriptor;
        Objects.requireNonNull(hookPoint, "hookPoint cannot be null");
        Objects.requireNonNull(callbackOwnerClass, "callbackOwnerClass cannot be null");
        Objects.requireNonNull(callbackMethodName, "callbackMethodName cannot be null");
    }

    public static MioMethodHook beforeEnter(
        final String id,
        final String targetClass,
        final String targetMethodName,
        final String callbackOwnerClass,
        final String callbackMethodName
    ) {
        return new MioMethodHook(id, targetClass, targetMethodName, "*", MioHookPoint.BEFORE_ENTER, callbackOwnerClass, callbackMethodName, 0);
    }

    public static MioMethodHook beforeReturn(
        final String id,
        final String targetClass,
        final String targetMethodName,
        final String callbackOwnerClass,
        final String callbackMethodName
    ) {
        return new MioMethodHook(id, targetClass, targetMethodName, "*", MioHookPoint.BEFORE_RETURN, callbackOwnerClass, callbackMethodName, 0);
    }
}
