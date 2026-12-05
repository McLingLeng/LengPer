package org.lengper.mio.api.mixin;

/**
 * 传入 {@link MioInject} 回调方法的运行时上下文，支持读取目标类/方法、读取实参列表、提前取消执行并覆写返回值。
 */
public final class MioCallbackInfo {

    private final String ownerClass;
    private final String methodName;
    private final Object targetInstance;
    private final Object[] arguments;
    private final boolean cancellable;
    private boolean cancelled;
    private boolean returnValueSet;
    private Object returnValue;

    public MioCallbackInfo(
        final String ownerClass,
        final String methodName,
        final Object targetInstance,
        final Object[] arguments,
        final boolean cancellable
    ) {
        this.ownerClass = ownerClass;
        this.methodName = methodName;
        this.targetInstance = targetInstance;
        this.arguments = arguments == null ? new Object[0] : arguments;
        this.cancellable = cancellable;
    }

    public String ownerClass() {
        return this.ownerClass;
    }

    public String methodName() {
        return this.methodName;
    }

    /** 若注入于实例方法则返回 {@code this}，静态方法返回 {@code null} */
    public Object targetInstance() {
        return this.targetInstance;
    }

    /** 传入目标方法的参数数组（基本类型已装箱） */
    public Object[] arguments() {
        return this.arguments;
    }

    public boolean isCancellable() {
        return this.cancellable;
    }

    public boolean isCancelled() {
        return this.cancelled;
    }

    public void cancel() {
        if (!this.cancellable) {
            throw new IllegalStateException(
                "Cannot cancel non-cancellable @MioInject on " + this.ownerClass + "#" + this.methodName
            );
        }
        this.cancelled = true;
    }

    public void setReturnValue(final Object value) {
        cancel();
        this.returnValue = value;
        this.returnValueSet = true;
    }

    public boolean hasReturnValue() {
        return this.returnValueSet;
    }

    public Object getReturnValue() {
        return this.returnValue;
    }

    public int getReturnInt() {
        return this.returnValue instanceof Number n ? n.intValue() : 0;
    }

    public long getReturnLong() {
        return this.returnValue instanceof Number n ? n.longValue() : 0L;
    }

    public float getReturnFloat() {
        return this.returnValue instanceof Number n ? n.floatValue() : 0.0f;
    }

    public double getReturnDouble() {
        return this.returnValue instanceof Number n ? n.doubleValue() : 0.0d;
    }

    public boolean getReturnBoolean() {
        return this.returnValue instanceof Boolean b && b;
    }
}
