package org.lengper.mio.runtime.bytecode;

import org.lengper.mio.api.bytecode.MioBytecodeTransformer;
import org.lengper.mio.api.bytecode.MioHookPoint;
import org.lengper.mio.api.bytecode.MioMethodHook;
import org.lengper.mio.api.bytecode.MioTransformContext;
import org.lengper.mio.api.bytecode.MioTransformerRecord;
import org.lengper.mio.api.bytecode.MioTransformerRegistry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.AdviceAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * LengPer 自研 ASM 9.10.1 字节码转换管线实现。
 * <p>
 * 支持：
 * 1. 原始 {@link MioBytecodeTransformer} 字节码级改造；
 * 2. 声明式 {@link MioMethodHook}（零 ASM 样板代码即可注入方法入口/返回回调）；
 * 3. 核心包安全护栏与多插件目标冲突检测；
 * 4. 完整转换审计日志。
 */
public final class DefaultMioTransformerRegistry implements MioTransformerRegistry {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Mio-Bytecode");

    private static final List<String> HARD_PROTECTED_PREFIXES = List.of(
        "java.",
        "javax.",
        "jdk.",
        "sun.",
        "com.sun.",
        "org.objectweb.asm.",
        "org.lengper.mio.api.",
        "org.lengper.mio.runtime.bytecode."
    );

    private static final List<String> CORE_PROTECTED_PREFIXES = List.of(
        "net.minecraft.",
        "org.bukkit.",
        "io.papermc."
    );

    private record RegisteredTransformer(String ownerPluginId, MioBytecodeTransformer transformer) {
    }

    private final boolean enabled;
    private final boolean allowCorePackageTransform;
    private final List<RegisteredTransformer> transformers = new CopyOnWriteArrayList<>();
    private final List<MioTransformerRecord> auditLog = new CopyOnWriteArrayList<>();

    public DefaultMioTransformerRegistry(final boolean enabled, final boolean allowCorePackageTransform) {
        this.enabled = enabled;
        this.allowCorePackageTransform = allowCorePackageTransform;
    }

    @Override
    public boolean isEnabled() {
        return this.enabled;
    }

    @Override
    public void registerTransformer(final String ownerPluginId, final MioBytecodeTransformer transformer) {
        Objects.requireNonNull(ownerPluginId, "ownerPluginId cannot be null");
        Objects.requireNonNull(transformer, "transformer cannot be null");
        if (!this.enabled) {
            LOGGER.warn("Bytecode transformation is disabled in config; ignoring transformer '{}' from '{}'",
                transformer.id(), ownerPluginId);
            return;
        }
        this.transformers.add(new RegisteredTransformer(ownerPluginId, transformer));
        LOGGER.info("Registered Mio bytecode transformer '{}' (owner={}, priority={}, targets={})",
            transformer.id(), ownerPluginId, transformer.priority(), transformer.targetClasses());
    }

    @Override
    public void registerMethodHook(final String ownerPluginId, final MioMethodHook hook) {
        Objects.requireNonNull(ownerPluginId, "ownerPluginId cannot be null");
        Objects.requireNonNull(hook, "hook cannot be null");
        registerTransformer(ownerPluginId, new DeclarativeMethodHookTransformer(hook));
    }

    @Override
    public void unregisterAll(final String ownerPluginId) {
        this.transformers.removeIf(reg -> reg.ownerPluginId().equals(ownerPluginId));
    }

    @Override
    public Collection<MioBytecodeTransformer> getTransformers() {
        return this.transformers.stream()
            .map(RegisteredTransformer::transformer)
            .toList();
    }

    @Override
    public List<MioTransformerRecord> getAuditLog() {
        return List.copyOf(this.auditLog);
    }

    @Override
    public Map<String, Set<String>> detectPotentialConflicts() {
        final Map<String, Set<String>> targetOwners = new LinkedHashMap<>();
        for (final RegisteredTransformer reg : this.transformers) {
            for (final String target : reg.transformer().targetClasses()) {
                targetOwners.computeIfAbsent(target, ignored -> new LinkedHashSet<>()).add(reg.ownerPluginId());
            }
        }
        final Map<String, Set<String>> conflicts = new LinkedHashMap<>();
        for (final Map.Entry<String, Set<String>> entry : targetOwners.entrySet()) {
            if (entry.getValue().size() > 1) {
                conflicts.put(entry.getKey(), Collections.unmodifiableSet(entry.getValue()));
            }
        }
        return Collections.unmodifiableMap(conflicts);
    }

    @Override
    public byte[] applyTransformers(final String className, final byte[] classBytes, final ClassLoader classLoader) {
        if (!this.enabled || classBytes == null || classBytes.length == 0 || isProtected(className)) {
            return classBytes;
        }

        final List<RegisteredTransformer> matching = new ArrayList<>();
        for (final RegisteredTransformer reg : this.transformers) {
            if (matchesAny(className, reg.transformer().targetClasses())) {
                matching.add(reg);
            }
        }
        if (matching.isEmpty()) {
            return classBytes;
        }

        matching.sort(Comparator.comparingInt(reg -> reg.transformer().priority()));

        byte[] current = classBytes;
        for (final RegisteredTransformer reg : matching) {
            final List<String> notes = new ArrayList<>();
            final Map<String, Object> attrs = new LinkedHashMap<>();
            final MioTransformContext ctx = new MioTransformContext() {
                @Override
                public String ownerPluginId() {
                    return reg.ownerPluginId();
                }

                @Override
                public ClassLoader classLoader() {
                    return classLoader;
                }

                @Override
                public Logger logger() {
                    return LOGGER;
                }

                @Override
                public void addNote(final String note) {
                    if (note != null && !note.isBlank()) {
                        notes.add(note);
                    }
                }

                @Override
                public Map<String, Object> attributes() {
                    return attrs;
                }
            };

            try {
                final int beforeLen = current.length;
                final byte[] next = reg.transformer().transform(className, current, ctx);
                final boolean modified = next != null && !Arrays.equals(current, next);
                if (next != null) {
                    current = next;
                }
                this.auditLog.add(new MioTransformerRecord(
                    reg.transformer().id(),
                    reg.ownerPluginId(),
                    className,
                    modified,
                    beforeLen,
                    current.length,
                    notes,
                    Instant.now()
                ));
            } catch (Throwable t) {
                LOGGER.error("Mio bytecode transformer '{}' (owner={}) failed on class '{}'; keeping previous bytecode",
                    reg.transformer().id(), reg.ownerPluginId(), className, t);
            }
        }
        return current;
    }

    private boolean isProtected(final String className) {
        for (final String prefix : HARD_PROTECTED_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        if (!this.allowCorePackageTransform) {
            for (final String prefix : CORE_PROTECTED_PREFIXES) {
                if (className.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesAny(final String className, final Set<String> patterns) {
        if (patterns == null || patterns.isEmpty()) {
            return false;
        }
        for (final String pattern : patterns) {
            if ("*".equals(pattern) || pattern.equals(className)) {
                return true;
            }
            if (pattern.endsWith(".*")) {
                final String prefix = pattern.substring(0, pattern.length() - 1);
                if (className.startsWith(prefix)) {
                    return true;
                }
            } else if (pattern.endsWith("*")) {
                final String prefix = pattern.substring(0, pattern.length() - 1);
                if (className.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 将声明式 {@link MioMethodHook} 编译为真实 ASM 9.10.1 字节码指令。
     */
    private static final class DeclarativeMethodHookTransformer implements MioBytecodeTransformer {

        private final MioMethodHook hook;
        private final Set<String> targets;

        private DeclarativeMethodHookTransformer(final MioMethodHook hook) {
            this.hook = hook;
            this.targets = Set.of(hook.targetClass());
        }

        @Override
        public String id() {
            return this.hook.id();
        }

        @Override
        public Set<String> targetClasses() {
            return this.targets;
        }

        @Override
        public int priority() {
            return this.hook.priority();
        }

        @Override
        public byte[] transform(final String className, final byte[] classBytes, final MioTransformContext context) {
            final ClassReader reader = new ClassReader(classBytes);
            final ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES) {
                @Override
                protected ClassLoader getClassLoader() {
                    return context.classLoader() != null ? context.classLoader() : super.getClassLoader();
                }
            };
            final boolean[] touched = {false};
            final String callbackInternalOwner = this.hook.callbackOwnerClass().replace('.', '/');

            final ClassVisitor cv = new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(
                    final int access,
                    final String name,
                    final String descriptor,
                    final String signature,
                    final String[] exceptions
                ) {
                    final MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                    final boolean nameMatches = "*".equals(hook.targetMethodName()) || hook.targetMethodName().equals(name);
                    final boolean descMatches = "*".equals(hook.targetMethodDescriptor()) || hook.targetMethodDescriptor().equals(descriptor);
                    if (!nameMatches || !descMatches || (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                        return mv;
                    }
                    touched[0] = true;
                    return new AdviceAdapter(Opcodes.ASM9, mv, access, name, descriptor) {
                        @Override
                        protected void onMethodEnter() {
                            if (hook.hookPoint() == MioHookPoint.BEFORE_ENTER) {
                                emitCallback();
                            }
                        }

                        @Override
                        protected void onMethodExit(final int opcode) {
                            if (hook.hookPoint() == MioHookPoint.BEFORE_RETURN && opcode != ATHROW) {
                                emitCallback();
                            }
                        }

                        private void emitCallback() {
                            visitLdcInsn(className);
                            visitLdcInsn(name);
                            visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                callbackInternalOwner,
                                hook.callbackMethodName(),
                                "(Ljava/lang/String;Ljava/lang/String;)V",
                                false
                            );
                        }
                    };
                }
            };

            reader.accept(cv, ClassReader.EXPAND_FRAMES);
            if (!touched[0]) {
                return classBytes;
            }
            context.addNote("Injected " + hook.hookPoint() + " hook into " + className + "#" + hook.targetMethodName());
            return writer.toByteArray();
        }
    }
}
