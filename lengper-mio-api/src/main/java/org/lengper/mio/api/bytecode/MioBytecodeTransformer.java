package org.lengper.mio.api.bytecode;

import java.util.Set;

/**
 * LengPer 自研字节码转换器接口（类模组核心底层扩展能力）。
 * <p>
 * 允许澪式插件在不依赖第三方 ModLoader 的情况下，以可控、可审计的方式在类加载期对目标类进行字节码增强。
 */
public interface MioBytecodeTransformer {

    /**
     * 转换器唯一标识（建议使用 {@code pluginId:transformerName}）。
     */
    String id();

    /**
     * 目标类集合：支持精确全限定类名（如 {@code com.example.Foo}）或包前缀通配（如 {@code com.example.*}）。
     */
    Set<String> targetClasses();

    /**
     * 执行优先级，数值越小越先执行。
     */
    default int priority() {
        return 0;
    }

    /**
     * 转换目标类字节码，返回修改后的字节数组；若不做修改可直接返回原 {@code classBytes}。
     */
    byte[] transform(String className, byte[] classBytes, MioTransformContext context);
}
