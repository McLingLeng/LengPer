package org.lengper.example.arcanetech;

/**
 * 演示自研字节码转换器的目标计算类。
 * 原始返回值为 15；加载时 {@link ArcaneDamageTransformer} 会通过 ASM 9 将其无侵入增强为 30。
 */
public final class ArcaneFormula {

    private ArcaneFormula() {
    }

    public static int baseSpellPower() {
        return 15;
    }
}
