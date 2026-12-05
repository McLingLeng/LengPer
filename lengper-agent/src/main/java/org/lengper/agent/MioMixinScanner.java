package org.lengper.agent;

import org.lengper.mio.api.mixin.MioAt;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯 ASM 静态字节码扫描器：在零类加载的前提下，从 {@code .mio.jar} 中扫描
 * {@code @MioMixin}、{@code @MioInject}、{@code @MioRedirect} 与 {@code @MioAccessor} 声明。
 */
public final class MioMixinScanner {

    private static final String DESC_MIXIN = "Lorg/lengper/mio/api/mixin/MioMixin;";
    private static final String DESC_INJECT = "Lorg/lengper/mio/api/mixin/MioInject;";
    private static final String DESC_REDIRECT = "Lorg/lengper/mio/api/mixin/MioRedirect;";
    private static final String DESC_ACCESSOR = "Lorg/lengper/mio/api/mixin/MioAccessor;";

    public record InjectRule(
        String handlerId,
        String pluginId,
        Path sourceJar,
        String targetClass,
        String targetMethod,
        String targetDescriptor,
        MioAt at,
        boolean cancellable,
        int priority,
        String mixinClassName,
        String handlerMethodName,
        String handlerDescriptor
    ) {
    }

    public record RedirectRule(
        String handlerId,
        String pluginId,
        Path sourceJar,
        String targetClass,
        String hostMethod,
        String hostDescriptor,
        String invokeOwnerInternal,
        String invokeName,
        String invokeDescriptor,
        int priority,
        String mixinClassName,
        String handlerMethodName,
        String handlerDescriptor
    ) {
    }

    public record ScanResult(
        List<InjectRule> injects,
        List<RedirectRule> redirects,
        List<MioAccessWidener.Rule> accessorWideners
    ) {
    }

    private MioMixinScanner() {
    }

    public static ScanResult scanClassBytes(
        final String pluginId,
        final Path sourceJar,
        final byte[] classBytes
    ) {
        final List<String> targets = new ArrayList<>();
        final int[] classPriority = {1000};
        final String[] classNameHolder = {null};
        final List<InjectRule> injects = new ArrayList<>();
        final List<RedirectRule> redirects = new ArrayList<>();
        final List<MioAccessWidener.Rule> accessors = new ArrayList<>();

        final ClassReader reader = new ClassReader(classBytes);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(
                final int version,
                final int access,
                final String name,
                final String signature,
                final String superName,
                final String[] interfaces
            ) {
                classNameHolder[0] = name.replace('/', '.');
            }

            @Override
            public AnnotationVisitor visitAnnotation(final String descriptor, final boolean visible) {
                if (DESC_MIXIN.equals(descriptor)) {
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitArray(final String name) {
                            if ("value".equals(name)) {
                                return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visit(final String ignored, final Object value) {
                                        if (value instanceof String s && !s.isBlank()) {
                                            targets.add(s.replace('/', '.'));
                                        }
                                    }
                                };
                            }
                            return null;
                        }

                        @Override
                        public void visit(final String name, final Object value) {
                            if ("priority".equals(name) && value instanceof Integer i) {
                                classPriority[0] = i;
                            }
                        }
                    };
                }
                return null;
            }

            @Override
            public MethodVisitor visitMethod(
                final int access,
                final String methodName,
                final String methodDesc,
                final String signature,
                final String[] exceptions
            ) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(final String descriptor, final boolean visible) {
                        if (DESC_INJECT.equals(descriptor)) {
                            final String[] targetMethod = {""};
                            final String[] targetDesc = {""};
                            final MioAt[] at = {MioAt.HEAD};
                            final boolean[] cancellable = {false};
                            final int[] priority = {classPriority[0]};

                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(final String name, final Object value) {
                                    switch (name) {
                                        case "method" -> targetMethod[0] = String.valueOf(value);
                                        case "descriptor" -> targetDesc[0] = String.valueOf(value);
                                        case "cancellable" -> cancellable[0] = Boolean.TRUE.equals(value);
                                        case "priority" -> priority[0] = ((Number) value).intValue();
                                        default -> {}
                                    }
                                }

                                @Override
                                public void visitEnum(final String name, final String enumDesc, final String value) {
                                    if ("at".equals(name)) {
                                        at[0] = MioAt.valueOf(value);
                                    }
                                }

                                @Override
                                public void visitEnd() {
                                    for (final String targetClass : targets) {
                                        final String hid = pluginId + ":" + classNameHolder[0] + "#" + methodName + "->" + targetClass + "#" + targetMethod[0];
                                        injects.add(new InjectRule(
                                            hid, pluginId, sourceJar, targetClass,
                                            targetMethod[0], targetDesc[0], at[0], cancellable[0], priority[0],
                                            classNameHolder[0], methodName, methodDesc
                                        ));
                                    }
                                }
                            };
                        }

                        if (DESC_REDIRECT.equals(descriptor)) {
                            final String[] hostMethod = {""};
                            final String[] hostDesc = {""};
                            final String[] invokeOwner = {""};
                            final String[] invokeName = {""};
                            final String[] invokeDesc = {""};
                            final int[] priority = {classPriority[0]};

                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(final String name, final Object value) {
                                    switch (name) {
                                        case "method" -> hostMethod[0] = String.valueOf(value);
                                        case "descriptor" -> hostDesc[0] = String.valueOf(value);
                                        case "targetOwner" -> invokeOwner[0] = String.valueOf(value).replace('.', '/');
                                        case "targetName" -> invokeName[0] = String.valueOf(value);
                                        case "targetDescriptor" -> invokeDesc[0] = String.valueOf(value);
                                        case "priority" -> priority[0] = ((Number) value).intValue();
                                        default -> {}
                                    }
                                }

                                @Override
                                public void visitEnd() {
                                    for (final String targetClass : targets) {
                                        final String hid = pluginId + ":" + classNameHolder[0] + "#" + methodName + "@redirect->" + targetClass + "#" + hostMethod[0];
                                        redirects.add(new RedirectRule(
                                            hid, pluginId, sourceJar, targetClass,
                                            hostMethod[0], hostDesc[0], invokeOwner[0], invokeName[0], invokeDesc[0],
                                            priority[0], classNameHolder[0], methodName, methodDesc
                                        ));
                                    }
                                }
                            };
                        }

                        if (DESC_ACCESSOR.equals(descriptor)) {
                            final String[] fieldName = {""};
                            final boolean[] mutable = {false};

                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(final String name, final Object value) {
                                    if ("field".equals(name)) fieldName[0] = String.valueOf(value);
                                    if ("mutable".equals(name)) mutable[0] = Boolean.TRUE.equals(value);
                                }

                                @Override
                                public void visitEnd() {
                                    for (final String targetClass : targets) {
                                        accessors.add(new MioAccessWidener.Rule(
                                            pluginId,
                                            mutable[0] ? MioAccessWidener.AccessKind.MUTABLE : MioAccessWidener.AccessKind.ACCESSIBLE,
                                            MioAccessWidener.TargetKind.FIELD,
                                            targetClass,
                                            fieldName[0],
                                            "*"
                                        ));
                                    }
                                }
                            };
                        }
                        return null;
                    }
                };
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        return new ScanResult(injects, redirects, accessors);
    }
}
