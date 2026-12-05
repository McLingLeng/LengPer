package org.lengper.example.arcanetech;

import org.lengper.mio.api.bytecode.MioBytecodeTransformer;
import org.lengper.mio.api.bytecode.MioTransformContext;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.Set;

/**
 * 示例自研 ASM 9 字节码转换器：在类加载阶段将 {@link ArcaneFormula#baseSpellPower()} 的魔力倍率由 15 增强为 30。
 */
public final class ArcaneDamageTransformer implements MioBytecodeTransformer {

    @Override
    public String id() {
        return "arcanetech:spell_power_boost";
    }

    @Override
    public Set<String> targetClasses() {
        return Set.of("org.lengper.example.arcanetech.ArcaneFormula");
    }

    @Override
    public byte[] transform(final String className, final byte[] classBytes, final MioTransformContext context) {
        final ClassReader reader = new ClassReader(classBytes);
        final ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(
                final int access,
                final String name,
                final String descriptor,
                final String signature,
                final String[] exceptions
            ) {
                final MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                if ("baseSpellPower".equals(name)) {
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override
                        public void visitIntInsn(final int opcode, final int operand) {
                            if (opcode == Opcodes.BIPUSH && operand == 15) {
                                super.visitIntInsn(Opcodes.BIPUSH, 30);
                            } else {
                                super.visitIntInsn(opcode, operand);
                            }
                        }
                    };
                }
                return mv;
            }
        }, 0);
        return writer.toByteArray();
    }
}
