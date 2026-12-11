package org.lengper.agent;

import org.lengper.mio.api.mixin.MioAt;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LengPer 自研声明式 Mixin 字节码织入引擎（ASM 9.10.1）。
 * <p>
 * 支持：
 * <ul>
 *   <li>多插件对同一目标类、同一目标方法的顺序可组合 {@code @MioInject(HEAD / RETURN / TAIL)}，完整支持可取消与返回值覆写；</li>
 *   <li>方法体内指定调用点的 {@code @MioRedirect} 重定向；</li>
 *   <li>零前置类加载的安全栈帧计算（{@code SafeFrameClassWriter}），兼容 Java 25 字节码验证器。</li>
 * </ul>
 */
public final class MioMixinWeaver {

    private static final String BRIDGE_INTERNAL = "org/lengper/agent/LengPerAgentBridge";
    private static final String CI_INTERNAL = "org/lengper/mio/api/mixin/MioCallbackInfo";
    private static final String CI_DESC = "L" + CI_INTERNAL + ";";
    private static final Type OBJECT_TYPE = Type.getType(Object.class);
    private static final Type OBJECT_ARRAY_TYPE = Type.getType(Object[].class);

    private final Map<String, List<MioMixinScanner.InjectRule>> injectsByClass = new ConcurrentHashMap<>();
    private final Map<String, List<MioMixinScanner.RedirectRule>> redirectsByClass = new ConcurrentHashMap<>();
    private int totalRules;
    private final Map<String, String> activeRedirects = new java.util.concurrent.ConcurrentHashMap<>();

    public void addInject(final MioMixinScanner.InjectRule rule) {
        final List<MioMixinScanner.InjectRule> list = this.injectsByClass
            .computeIfAbsent(rule.targetClass(), ignored -> new ArrayList<>());
        list.add(rule);
        list.sort(Comparator.comparingInt(MioMixinScanner.InjectRule::priority));
        LengPerAgentBridge.registerHandlerBinding(new LengPerAgentBridge.HandlerBinding(
            rule.handlerId(), rule.pluginId(), rule.sourceJar(),
            rule.mixinClassName(), rule.handlerMethodName(), rule.handlerDescriptor(), false
        ));
        this.totalRules++;
    }

    public void addRedirect(final MioMixinScanner.RedirectRule rule) {
        final List<MioMixinScanner.RedirectRule> list = this.redirectsByClass
            .computeIfAbsent(rule.targetClass(), ignored -> new ArrayList<>());
        list.add(rule);
        list.sort(Comparator.comparingInt(MioMixinScanner.RedirectRule::priority));
        LengPerAgentBridge.registerHandlerBinding(new LengPerAgentBridge.HandlerBinding(
            rule.handlerId(), rule.pluginId(), rule.sourceJar(),
            rule.mixinClassName(), rule.handlerMethodName(), rule.handlerDescriptor(), true
        ));
        this.totalRules++;
    }

    public boolean targetsClass(final String className) {
        return this.injectsByClass.containsKey(className) || this.redirectsByClass.containsKey(className);
    }

    public int ruleCount() {
        return this.totalRules;
    }

    public byte[] weave(final String className, final byte[] classBytes, final ClassLoader loader) {
        final List<MioMixinScanner.InjectRule> classInjects = this.injectsByClass.getOrDefault(className, List.of());
        final List<MioMixinScanner.RedirectRule> classRedirects = this.redirectsByClass.getOrDefault(className, List.of());
        if (classInjects.isEmpty() && classRedirects.isEmpty()) {
            return classBytes;
        }

        final ClassReader reader = new ClassReader(classBytes);
        final org.objectweb.asm.tree.ClassNode classNode = new org.objectweb.asm.tree.ClassNode(Opcodes.ASM9);
        reader.accept(classNode, 0);

        // Mixin-style target signature validation & redirect conflict detection
        for (final MioMixinScanner.InjectRule rule : classInjects) {
            final boolean found = classNode.methods.stream().anyMatch(m -> m.name.equals(rule.targetMethodName()));
            if (!found) {
                System.err.println("[LengPer-Mixin] Warning: @MioInject target method '" + className + "#"
                    + rule.targetMethodName() + "' not found (upstream signature changed?). Skipping safely.");
            }
        }
        for (final MioMixinScanner.RedirectRule rule : classRedirects) {
            final String conflictKey = className + "#" + rule.targetMethodName() + "->" + rule.redirectTargetOwner() + "#" + rule.redirectTargetMethod();
            final String prev = this.activeRedirects.putIfAbsent(conflictKey, rule.mixinClassName());
            if (prev != null && !prev.equals(rule.mixinClassName())) {
                System.err.println("[LengPer-Mixin] Conflict: @MioRedirect on '" + conflictKey
                    + "' already claimed by " + prev + " (incoming: " + rule.mixinClassName() + ").");
            }
        }

        final ClassWriter writer = new SafeFrameClassWriter(reader, loader);

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(
                final int access,
                final String name,
                final String descriptor,
                final String signature,
                final String[] exceptions
            ) {
                final MethodVisitor base = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (base == null || (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                    return base;
                }

                final List<MioMixinScanner.InjectRule> methodInjects = classInjects.stream()
                    .filter(r -> r.targetMethod().equals(name)
                        && (r.targetDescriptor().isEmpty() || r.targetDescriptor().equals(descriptor)))
                    .toList();
                final List<MioMixinScanner.RedirectRule> methodRedirects = classRedirects.stream()
                    .filter(r -> r.hostMethod().equals(name)
                        && (r.hostDescriptor().isEmpty() || r.hostDescriptor().equals(descriptor)))
                    .toList();

                if (methodInjects.isEmpty() && methodRedirects.isEmpty()) {
                    return base;
                }
                return new WeavingAdviceAdapter(base, access, className, name, descriptor, methodInjects, methodRedirects);
            }
        }, ClassReader.EXPAND_FRAMES);

        return writer.toByteArray();
    }

    private static final class WeavingAdviceAdapter extends AdviceAdapter {

        private final String ownerClass;
        private final String methodName;
        private final String methodDesc;
        private final boolean isStatic;
        private final Type returnType;
        private final List<MioMixinScanner.InjectRule> headInjects;
        private final List<MioMixinScanner.InjectRule> exitInjects;
        private final List<MioMixinScanner.RedirectRule> redirects;

        WeavingAdviceAdapter(
            final MethodVisitor mv,
            final int access,
            final String ownerClass,
            final String methodName,
            final String methodDesc,
            final List<MioMixinScanner.InjectRule> injects,
            final List<MioMixinScanner.RedirectRule> redirects
        ) {
            super(Opcodes.ASM9, mv, access, methodName, methodDesc);
            this.ownerClass = ownerClass;
            this.methodName = methodName;
            this.methodDesc = methodDesc;
            this.isStatic = (access & Opcodes.ACC_STATIC) != 0;
            this.returnType = Type.getReturnType(methodDesc);
            this.headInjects = injects.stream().filter(r -> r.at() == MioAt.HEAD).toList();
            this.exitInjects = injects.stream().filter(r -> r.at() == MioAt.RETURN || r.at() == MioAt.TAIL).toList();
            this.redirects = redirects;
        }

        @Override
        protected void onMethodEnter() {
            for (final MioMixinScanner.InjectRule rule : this.headInjects) {
                emitInject(rule, true);
            }
        }

        @Override
        protected void onMethodExit(final int opcode) {
            if (opcode == Opcodes.ATHROW || this.exitInjects.isEmpty()) {
                return;
            }
            for (final MioMixinScanner.InjectRule rule : this.exitInjects) {
                emitInject(rule, false);
            }
        }

        @Override
        public void visitMethodInsn(
            final int opcodeAndSource,
            final String owner,
            final String name,
            final String descriptor,
            final boolean isInterface
        ) {
            for (final MioMixinScanner.RedirectRule r : this.redirects) {
                if (r.invokeOwnerInternal().equals(owner)
                    && r.invokeName().equals(name)
                    && (r.invokeDescriptor().isEmpty() || r.invokeDescriptor().equals(descriptor))) {
                    emitRedirect(r, opcodeAndSource, owner, descriptor);
                    return;
                }
            }
            super.visitMethodInsn(opcodeAndSource, owner, name, descriptor, isInterface);
        }

        private void emitInject(final MioMixinScanner.InjectRule rule, final boolean allowEarlyReturn) {
            final int ciLocal = newLocal(Type.getType(CI_DESC));
            // new MioCallbackInfo(ownerClass, methodName, thisOrNull, argsArray, cancellable)
            mv.visitTypeInsn(Opcodes.NEW, CI_INTERNAL);
            mv.visitInsn(Opcodes.DUP);
            mv.visitLdcInsn(this.ownerClass);
            mv.visitLdcInsn(this.methodName);
            if (this.isStatic || "<init>".equals(this.methodName)) {
                mv.visitInsn(Opcodes.ACONST_NULL);
            } else {
                mv.visitVarInsn(Opcodes.ALOAD, 0);
            }
            loadArgArray();
            mv.visitInsn(rule.cancellable() ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
            mv.visitMethodInsn(
                Opcodes.INVOKESPECIAL,
                CI_INTERNAL,
                "<init>",
                "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;[Ljava/lang/Object;Z)V",
                false
            );
            mv.visitVarInsn(Opcodes.ASTORE, ciLocal);

            // LengPerAgentBridge.invokeInject(handlerId, ci)
            mv.visitLdcInsn(rule.handlerId());
            mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
            mv.visitMethodInsn(
                Opcodes.INVOKESTATIC,
                BRIDGE_INTERNAL,
                "invokeInject",
                "(Ljava/lang/String;" + CI_DESC + ")V",
                false
            );

            if (allowEarlyReturn && rule.cancellable()) {
                final Label continueLabel = new Label();
                mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z", false);
                mv.visitJumpInsn(Opcodes.IFEQ, continueLabel);

                emitReturnFromCallbackInfo(ciLocal);
                mv.visitLabel(continueLabel);
            }
        }

        private void emitReturnFromCallbackInfo(final int ciLocal) {
            switch (this.returnType.getSort()) {
                case Type.VOID -> mv.visitInsn(Opcodes.RETURN);
                case Type.BOOLEAN -> {
                    mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "getReturnBoolean", "()Z", false);
                    mv.visitInsn(Opcodes.IRETURN);
                }
                case Type.BYTE, Type.CHAR, Type.SHORT, Type.INT -> {
                    mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "getReturnInt", "()I", false);
                    mv.visitInsn(Opcodes.IRETURN);
                }
                case Type.LONG -> {
                    mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "getReturnLong", "()J", false);
                    mv.visitInsn(Opcodes.LRETURN);
                }
                case Type.FLOAT -> {
                    mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "getReturnFloat", "()F", false);
                    mv.visitInsn(Opcodes.FRETURN);
                }
                case Type.DOUBLE -> {
                    mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "getReturnDouble", "()D", false);
                    mv.visitInsn(Opcodes.DRETURN);
                }
                default -> {
                    mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CI_INTERNAL, "getReturnValue", "()Ljava/lang/Object;", false);
                    if (!"java/lang/Object".equals(this.returnType.getInternalName())) {
                        mv.visitTypeInsn(Opcodes.CHECKCAST, this.returnType.getInternalName());
                    }
                    mv.visitInsn(Opcodes.ARETURN);
                }
            }
        }

        private void emitRedirect(
            final MioMixinScanner.RedirectRule rule,
            final int opcode,
            final String targetOwner,
            final String targetDescriptor
        ) {
            final boolean isStaticCall = (opcode == Opcodes.INVOKESTATIC);
            final Type[] paramTypes = Type.getArgumentTypes(targetDescriptor);
            final int totalArgs = paramTypes.length + (isStaticCall ? 0 : 1);
            final Type[] fullTypes = new Type[totalArgs];
            int idx = 0;
            if (!isStaticCall) {
                fullTypes[idx++] = Type.getObjectType(targetOwner);
            }
            for (final Type pt : paramTypes) {
                fullTypes[idx++] = pt;
            }

            // Spill operand stack arguments (top-to-bottom = reverse order) into local variables
            final int[] argLocals = new int[totalArgs];
            for (int i = totalArgs - 1; i >= 0; i--) {
                argLocals[i] = newLocal(fullTypes[i]);
                storeLocal(argLocals[i], fullTypes[i]);
            }

            // Pack into Object[]
            final int arrayLocal = newLocal(OBJECT_ARRAY_TYPE);
            push(totalArgs);
            newArray(OBJECT_TYPE);
            storeLocal(arrayLocal, OBJECT_ARRAY_TYPE);
            for (int i = 0; i < totalArgs; i++) {
                loadLocal(arrayLocal, OBJECT_ARRAY_TYPE);
                push(i);
                loadLocal(argLocals[i], fullTypes[i]);
                box(fullTypes[i]);
                arrayStore(OBJECT_TYPE);
            }

            // Call LengPerAgentBridge.invokeRedirect(handlerId, args)
            mv.visitLdcInsn(rule.handlerId());
            loadLocal(arrayLocal, OBJECT_ARRAY_TYPE);
            mv.visitMethodInsn(
                Opcodes.INVOKESTATIC,
                BRIDGE_INTERNAL,
                "invokeRedirect",
                "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;",
                false
            );

            // Convert result to expected call-site return type
            final Type callReturn = Type.getReturnType(targetDescriptor);
            if (callReturn.getSort() == Type.VOID) {
                pop();
            } else if (callReturn.getSort() == Type.OBJECT || callReturn.getSort() == Type.ARRAY) {
                if (!"java/lang/Object".equals(callReturn.getInternalName())) {
                    checkCast(callReturn);
                }
            } else {
                unbox(callReturn);
            }
        }
    }

    /**
     * 安全的栈帧计算 ClassWriter：在不触发目标类提前加载的前提下生成合法 JDK 25 StackMapTable。
     */
    private static final class SafeFrameClassWriter extends ClassWriter {

        private final ClassLoader loader;

        SafeFrameClassWriter(final ClassReader reader, final ClassLoader loader) {
            super(reader, ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
            this.loader = loader != null ? loader : ClassLoader.getSystemClassLoader();
        }

        @Override
        protected ClassLoader getClassLoader() {
            return this.loader;
        }

        @Override
        protected String getCommonSuperClass(final String type1, final String type2) {
            if (type1.equals(type2)) {
                return type1;
            }
            try {
                return super.getCommonSuperClass(type1, type2);
            } catch (Throwable ignored) {
                // Safe fallback during Pre-Main before Minecraft / Bukkit hierarchy is loaded
                return "java/lang/Object";
            }
        }
    }
}
