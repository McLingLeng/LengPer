package org.lengper.agent;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.List;

/**
 * JVM {@code ClassFileTransformer} 管线：在 {@code net.minecraft.*}、{@code org.bukkit.*}、{@code io.papermc.*}
 * 及任意应用类首次进入 JVM 前依次执行：
 * <ol>
 *   <li>Stage 1: 自研 AccessWidener（{@code *.mio.aw}）放开私有/final 限制；</li>
 *   <li>Stage 2: 自研声明式 {@code @MioMixin} / {@code @MioInject} / {@code @MioRedirect} 织入引擎。</li>
 * </ol>
 */
public final class LengPerPreMainTransformer implements ClassFileTransformer {

    private static final List<String> HARD_PROTECTED_PREFIXES = List.of(
        "java.",
        "javax.",
        "jdk.",
        "sun.",
        "com.sun.",
        "org.objectweb.asm.",
        "org.lengper.agent.",
        "org.lengper.mio.api."
    );

    private final MioAccessWidener accessWidener;
    private final MioMixinWeaver mixinWeaver;

    public LengPerPreMainTransformer(final MioAccessWidener accessWidener, final MioMixinWeaver mixinWeaver) {
        this.accessWidener = accessWidener;
        this.mixinWeaver = mixinWeaver;
    }

    @Override
    public byte[] transform(
        final ClassLoader loader,
        final String internalClassName,
        final Class<?> classBeingRedefined,
        final ProtectionDomain protectionDomain,
        final byte[] classfileBuffer
    ) {
        if (internalClassName == null || classfileBuffer == null) {
            return null;
        }
        final String className = internalClassName.replace('/', '.');
        if (isHardProtected(className)) {
            return null;
        }

        final boolean awMatch = this.accessWidener.targetsClass(className);
        final boolean mixinMatch = this.mixinWeaver.targetsClass(className);
        if (!awMatch && !mixinMatch) {
            return null;
        }

        byte[] current = classfileBuffer;
        boolean modified = false;

        if (awMatch) {
            try {
                current = this.accessWidener.apply(className, current);
                modified = true;
            } catch (Throwable t) {
                System.err.println("[LengPer-Agent] AccessWidener failed on " + className + ": " + t);
                t.printStackTrace(System.err);
            }
        }

        if (mixinMatch) {
            try {
                current = this.mixinWeaver.weave(className, current, loader);
                modified = true;
            } catch (Throwable t) {
                System.err.println("[LengPer-Agent] @MioMixin weave failed on " + className + ": " + t);
                t.printStackTrace(System.err);
            }
        }

        if (modified) {
            LengPerAgentBridge.recordTransformedClass(className);
            return current;
        }
        return null;
    }

    private static boolean isHardProtected(final String className) {
        for (final String prefix : HARD_PROTECTED_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
