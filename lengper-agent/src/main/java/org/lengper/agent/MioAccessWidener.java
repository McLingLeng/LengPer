package org.lengper.agent;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LengPer 自研 AccessWidener（{@code *.mio.aw}）解析与 ASM 9.10.1 字节码访问权限放开器。
 * <p>
 * 支持语法：
 * <pre>
 * mioAccessWidener v1
 * accessible class  net.minecraft.server.Example
 * extendable class  net.minecraft.world.level.block.Block
 * accessible method net.minecraft.server.MinecraftServer tickServer (Ljava/util/function/BooleanSupplier;)V
 * extendable method net.minecraft.world.entity.LivingEntity hurt *
 * accessible field  net.minecraft.server.MinecraftServer tickCount I
 * mutable    field  net.minecraft.world.level.block.Block stateDefinition *
 * </pre>
 */
public final class MioAccessWidener {

    public enum AccessKind {
        ACCESSIBLE,
        EXTENDABLE,
        MUTABLE
    }

    public enum TargetKind {
        CLASS,
        METHOD,
        FIELD
    }

    public record Rule(
        String ownerPluginId,
        AccessKind accessKind,
        TargetKind targetKind,
        String className,      // dot-separated, e.g. net.minecraft.server.MinecraftServer
        String memberName,     // null for CLASS
        String memberDesc      // null or "*" for wildcard
    ) {
    }

    private final Map<String, List<Rule>> rulesByClass = new ConcurrentHashMap<>();
    private final List<Rule> allRules = new ArrayList<>();

    public void parse(final String ownerPluginId, final String content) {
        if (content == null || content.isBlank()) {
            return;
        }
        final String[] lines = content.split("\\R");
        for (final String rawLine : lines) {
            final int commentIdx = rawLine.indexOf('#');
            final String line = (commentIdx >= 0 ? rawLine.substring(0, commentIdx) : rawLine).trim();
            if (line.isEmpty() || line.startsWith("mioAccessWidener") || line.startsWith("mio-aw")) {
                continue;
            }
            final String[] parts = line.split("\\s+");
            if (parts.length < 3) {
                throw new IllegalArgumentException("Invalid .mio.aw line: " + rawLine);
            }
            final AccessKind access = AccessKind.valueOf(parts[0].toUpperCase(Locale.ROOT));
            final TargetKind target = TargetKind.valueOf(parts[1].toUpperCase(Locale.ROOT));
            final String className = parts[2].replace('/', '.');

            if (target == TargetKind.CLASS) {
                addRule(new Rule(ownerPluginId, access, target, className, null, null));
            } else {
                if (parts.length < 4) {
                    throw new IllegalArgumentException("Member .mio.aw line requires name: " + rawLine);
                }
                final String memberName = parts[3];
                final String memberDesc = parts.length >= 5 ? parts[4] : "*";
                addRule(new Rule(ownerPluginId, access, target, className, memberName, memberDesc));
            }
        }
    }

    public void addRule(final Rule rule) {
        this.allRules.add(rule);
        this.rulesByClass.computeIfAbsent(rule.className(), ignored -> new ArrayList<>()).add(rule);
    }

    public boolean targetsClass(final String className) {
        return this.rulesByClass.containsKey(className);
    }

    public Set<String> targetedClasses() {
        return Set.copyOf(this.rulesByClass.keySet());
    }

    public int ruleCount() {
        return this.allRules.size();
    }

    public byte[] apply(final String className, final byte[] classBytes) {
        final List<Rule> rules = this.rulesByClass.get(className);
        if (rules == null || rules.isEmpty()) {
            return classBytes;
        }
        final String internalClassName = className.replace('.', '/');
        final ClassReader reader = new ClassReader(classBytes);
        final ClassWriter writer = new ClassWriter(reader, 0);

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(
                final int version,
                int access,
                final String name,
                final String signature,
                final String superName,
                final String[] interfaces
            ) {
                for (final Rule r : rules) {
                    if (r.targetKind() == TargetKind.CLASS) {
                        access = widenClassAccess(access, r.accessKind());
                    } else if (r.accessKind() == AccessKind.ACCESSIBLE || r.accessKind() == AccessKind.EXTENDABLE) {
                        // Ensure enclosing class is also public when widening its members
                        access = makePublic(access);
                    }
                }
                super.visit(version, access, name, signature, superName, interfaces);
            }

            @Override
            public void visitInnerClass(final String name, final String outerName, final String innerName, int access) {
                if (internalClassName.equals(name)) {
                    for (final Rule r : rules) {
                        if (r.targetKind() == TargetKind.CLASS) {
                            access = widenClassAccess(access, r.accessKind());
                        } else {
                            access = makePublic(access);
                        }
                    }
                }
                super.visitInnerClass(name, outerName, innerName, access);
            }

            @Override
            public FieldVisitor visitField(
                int access,
                final String name,
                final String descriptor,
                final String signature,
                final Object value
            ) {
                for (final Rule r : rules) {
                    if (r.targetKind() == TargetKind.FIELD && matchesMember(r, name, descriptor)) {
                        access = widenFieldAccess(access, r.accessKind());
                    }
                }
                return super.visitField(access, name, descriptor, signature, value);
            }

            @Override
            public MethodVisitor visitMethod(
                int access,
                final String name,
                final String descriptor,
                final String signature,
                final String[] exceptions
            ) {
                for (final Rule r : rules) {
                    if (r.targetKind() == TargetKind.METHOD && matchesMember(r, name, descriptor)) {
                        access = widenMethodAccess(access, r.accessKind());
                    }
                }
                return super.visitMethod(access, name, descriptor, signature, exceptions);
            }
        }, 0);

        return writer.toByteArray();
    }

    private static boolean matchesMember(final Rule rule, final String name, final String descriptor) {
        if (!"*".equals(rule.memberName()) && !rule.memberName().equals(name)) {
            return false;
        }
        return rule.memberDesc() == null || "*".equals(rule.memberDesc()) || rule.memberDesc().equals(descriptor);
    }

    private static int makePublic(final int access) {
        return (access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
    }

    private static int widenClassAccess(int access, final AccessKind kind) {
        access = makePublic(access);
        if (kind == AccessKind.EXTENDABLE) {
            access &= ~Opcodes.ACC_FINAL;
        }
        return access;
    }

    private static int widenFieldAccess(int access, final AccessKind kind) {
        access = makePublic(access);
        if (kind == AccessKind.MUTABLE) {
            access &= ~Opcodes.ACC_FINAL;
        }
        return access;
    }

    private static int widenMethodAccess(int access, final AccessKind kind) {
        access = makePublic(access);
        if (kind == AccessKind.EXTENDABLE) {
            access &= ~Opcodes.ACC_FINAL;
        }
        return access;
    }
}
