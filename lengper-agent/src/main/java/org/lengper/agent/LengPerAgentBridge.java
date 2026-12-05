package org.lengper.agent;

import org.lengper.mio.api.mixin.MioCallbackInfo;
import org.lengper.mio.api.sync.MioAgentStatus;

import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LengPer Pre-Main JVM Agent 与运行时引擎之间的全局静态桥接器。
 * <p>
 * 被织入 {@code net.minecraft.*} 等原版类中的字节码通过本桥接器以跨类加载器安全的方式调用
 * {@code @MioInject} / {@code @MioRedirect} 处理器，避免父/子类加载器可见性冲突。
 */
public final class LengPerAgentBridge {

    public static final String AGENT_VERSION = "1.0.0-26.2";

    private static final AtomicBoolean ATTACHED = new AtomicBoolean(false);
    private static volatile Instrumentation instrumentation;
    private static volatile int accessWidenerRuleCount;
    private static volatile int mixinRuleCount;
    private static volatile int preMainTransformerCount;

    private static final Set<String> TRANSFORMED_CLASSES = ConcurrentHashMap.newKeySet();
    private static final List<String> TRANSFORMED_ORDER = new CopyOnWriteArrayList<>();

    /** handlerId -> lazy handler descriptor */
    private static final Map<String, HandlerBinding> HANDLER_BINDINGS = new ConcurrentHashMap<>();
    /** handlerId -> resolved MethodHandle */
    private static final Map<String, MethodHandle> RESOLVED_HANDLES = new ConcurrentHashMap<>();
    /** pluginId -> dedicated classloader used if handler fires before MioEngine attaches */
    private static final Map<String, ClassLoader> PLUGIN_LOADERS = new ConcurrentHashMap<>();

    public record HandlerBinding(
        String handlerId,
        String pluginId,
        Path sourceJar,
        String mixinClassName,
        String methodName,
        String methodDescriptor,
        boolean isRedirect
    ) {
    }

    private LengPerAgentBridge() {
    }

    static void markAttached(
        final Instrumentation inst,
        final int awRules,
        final int mixinRules,
        final int preMainTransformers
    ) {
        instrumentation = inst;
        accessWidenerRuleCount = awRules;
        mixinRuleCount = mixinRules;
        preMainTransformerCount = preMainTransformers;
        ATTACHED.set(true);
    }

    public static void registerHandlerBinding(final HandlerBinding binding) {
        HANDLER_BINDINGS.put(binding.handlerId(), binding);
        RESOLVED_HANDLES.remove(binding.handlerId());
    }

    /**
     * 当 {@code LengPerMioEngine} 正式为插件创建或热重载 {@code MioClassLoader} 时，
     * 将对应插件的最新类加载器绑定给 Agent 桥接层，使已织入 NMS 的字节码无缝切换到新版本处理器。
     */
    public static void bindPluginClassLoader(final String pluginId, final ClassLoader classLoader) {
        if (pluginId == null || classLoader == null) {
            return;
        }
        PLUGIN_LOADERS.put(pluginId, classLoader);
        // Invalidate cached MethodHandles belonging to this plugin so next invocation picks up reloaded class
        for (final HandlerBinding b : HANDLER_BINDINGS.values()) {
            if (pluginId.equals(b.pluginId())) {
                RESOLVED_HANDLES.remove(b.handlerId());
            }
        }
    }

    static void recordTransformedClass(final String className) {
        if (TRANSFORMED_CLASSES.add(className)) {
            TRANSFORMED_ORDER.add(className);
        }
    }

    public static boolean isAttached() {
        return ATTACHED.get();
    }

    public static Instrumentation getInstrumentation() {
        return instrumentation;
    }

    public static MioAgentStatus getStatus() {
        if (!ATTACHED.get()) {
            return MioAgentStatus.DETACHED;
        }
        final List<String> sample = new ArrayList<>();
        final int limit = Math.min(50, TRANSFORMED_ORDER.size());
        for (int i = 0; i < limit; i++) {
            sample.add(TRANSFORMED_ORDER.get(i));
        }
        return new MioAgentStatus(
            true,
            AGENT_VERSION,
            accessWidenerRuleCount,
            mixinRuleCount,
            preMainTransformerCount,
            TRANSFORMED_CLASSES.size(),
            sample
        );
    }

    /**
     * 运行时重转换已加载类（仅限方法体变更，JVM JVMTI 约束不允许增删字段）。
     */
    public static boolean retransform(final Class<?>... classes) {
        final Instrumentation inst = instrumentation;
        if (inst == null || !inst.isRetransformClassesSupported() || classes == null || classes.length == 0) {
            return false;
        }
        try {
            inst.retransformClasses(classes);
            return true;
        } catch (Throwable t) {
            System.err.println("[LengPer-Agent] Failed to retransform classes: " + t.getMessage());
            return false;
        }
    }

    /**
     * 由织入到目标方法字节码中的指令直接调用（{@code @MioInject}）。
     */
    public static void invokeInject(final String handlerId, final MioCallbackInfo ci) {
        try {
            final MethodHandle mh = resolveHandle(handlerId);
            if (mh != null) {
                mh.invokeExact(ci);
            }
        } catch (Throwable t) {
            System.err.println("[LengPer-Agent] Error in @MioInject handler '" + handlerId + "': " + t);
            t.printStackTrace(System.err);
        }
    }

    /**
     * 由织入到目标方法字节码中的调用重定向指令直接调用（{@code @MioRedirect}）。
     */
    public static Object invokeRedirect(final String handlerId, final Object[] args) {
        try {
            final MethodHandle mh = resolveHandle(handlerId);
            if (mh == null) {
                throw new IllegalStateException("Unresolved @MioRedirect handler: " + handlerId);
            }
            return mh.invokeWithArguments(args == null ? new Object[0] : args);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException("[LengPer-Agent] Error in @MioRedirect handler '" + handlerId + "'", t);
        }
    }

    private static MethodHandle resolveHandle(final String handlerId) throws Throwable {
        MethodHandle cached = RESOLVED_HANDLES.get(handlerId);
        if (cached != null) {
            return cached;
        }
        final HandlerBinding binding = HANDLER_BINDINGS.get(handlerId);
        if (binding == null) {
            return null;
        }
        final ClassLoader loader = PLUGIN_LOADERS.computeIfAbsent(binding.pluginId(), id -> {
            try {
                return new URLClassLoader(
                    "LengPerAgentPlugin-" + id,
                    new URL[]{binding.sourceJar().toUri().toURL()},
                    LengPerAgentBridge.class.getClassLoader()
                );
            } catch (Exception e) {
                throw new IllegalStateException("Failed to create agent loader for " + id, e);
            }
        });
        final Class<?> mixinClass = Class.forName(binding.mixinClassName(), true, loader);
        final Method targetMethod = findMethod(mixinClass, binding.methodName(), binding.methodDescriptor(), binding.isRedirect());
        targetMethod.setAccessible(true);
        final MethodHandle mh = MethodHandles.lookup().unreflect(targetMethod);
        final MethodHandle adapted = binding.isRedirect()
            ? mh
            : mh.asType(java.lang.invoke.MethodType.methodType(void.class, MioCallbackInfo.class));
        RESOLVED_HANDLES.put(handlerId, adapted);
        return adapted;
    }

    private static Method findMethod(
        final Class<?> clazz,
        final String name,
        final String descriptor,
        final boolean isRedirect
    ) throws NoSuchMethodException {
        for (final Method m : clazz.getDeclaredMethods()) {
            if (!m.getName().equals(name)) {
                continue;
            }
            if (!isRedirect) {
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == MioCallbackInfo.class) {
                    return m;
                }
            } else {
                if (descriptor == null || descriptor.isEmpty() || org.objectweb.asm.Type.getMethodDescriptor(m).equals(descriptor)) {
                    return m;
                }
            }
        }
        throw new NoSuchMethodException(clazz.getName() + "#" + name + descriptor);
    }
}
