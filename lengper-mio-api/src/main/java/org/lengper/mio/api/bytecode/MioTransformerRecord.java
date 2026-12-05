package org.lengper.mio.api.bytecode;

import java.time.Instant;
import java.util.List;

/**
 * 单次字节码转换执行的审计记录。
 */
public record MioTransformerRecord(
    String transformerId,
    String ownerPluginId,
    String targetClass,
    boolean modified,
    int originalSize,
    int transformedSize,
    List<String> notes,
    Instant timestamp
) {
    public MioTransformerRecord {
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
