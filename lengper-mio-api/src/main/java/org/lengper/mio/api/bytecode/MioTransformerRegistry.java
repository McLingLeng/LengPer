package org.lengper.mio.api.bytecode;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 自研字节码转换器注册中心：负责管理所有澪式插件注册的转换器、安全包拦截、冲突检测与审计日志。
 */
public interface MioTransformerRegistry {

    boolean isEnabled();

    void registerTransformer(String ownerPluginId, MioBytecodeTransformer transformer);

    void registerMethodHook(String ownerPluginId, MioMethodHook hook);

    void unregisterAll(String ownerPluginId);

    Collection<MioBytecodeTransformer> getTransformers();

    List<MioTransformerRecord> getAuditLog();

    /**
     * 检查是否被多个不同插件同时转换的冲突类（className -> 涉及的插件 ID 集合）。
     */
    Map<String, Set<String>> detectPotentialConflicts();

    /**
     * 对给定的类字节码按优先级依次执行所有匹配的转换器。
     */
    byte[] applyTransformers(String className, byte[] classBytes, ClassLoader classLoader);
}
