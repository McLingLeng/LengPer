package org.lengper.mio.api.bytecode;

import org.slf4j.Logger;

import java.util.Map;

/**
 * 字节码转换阶段上下文，提供诊断、日志与轻量属性共享能力。
 */
public interface MioTransformContext {

    String ownerPluginId();

    ClassLoader classLoader();

    Logger logger();

    /**
     * 记录一条本次转换的摘要说明，供 {@code /mio registry transformers} 与兼容报告审计。
     */
    void addNote(String note);

    Map<String, Object> attributes();
}
