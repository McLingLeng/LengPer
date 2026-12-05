package org.lengper.mio.api.sync;

import java.util.List;

/**
 * LengPer Pre-Main JVM 字节码注入代理（{@code lengper-agent}）的实时诊断状态。
 */
public record MioAgentStatus(
    boolean attached,
    String agentVersion,
    int accessWidenerRules,
    int declarativeMixinRules,
    int preMainTransformers,
    int transformedClassCount,
    List<String> transformedClassesSample
) {
    public static final MioAgentStatus DETACHED = new MioAgentStatus(
        false, "detached", 0, 0, 0, 0, List.of()
    );

    public MioAgentStatus {
        agentVersion = agentVersion == null ? "unknown" : agentVersion;
        transformedClassesSample = transformedClassesSample == null ? List.of() : List.copyOf(transformedClassesSample);
    }
}
