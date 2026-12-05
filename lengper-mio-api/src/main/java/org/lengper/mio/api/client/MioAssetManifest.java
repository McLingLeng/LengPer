package org.lengper.mio.api.client;

import java.util.List;

/**
 * 服务端资产内容寻址清单（CAS Manifest）：
 * 描述每个携带 {@code assets/} 的 {@code .mio.jar} 压缩资产包及其 SHA-256 哈希，供客户端秒级比对本地缓存并按需拉取增量切片。
 */
public record MioAssetManifest(
    int protocolVersion,
    String minecraftVersion,
    long generatedAtEpochMs,
    List<BundleEntry> bundles
) {
    public MioAssetManifest {
        bundles = bundles == null ? List.of() : List.copyOf(bundles);
    }

    public record BundleEntry(
        String pluginId,
        String pluginVersion,
        String sha256,
        int fileCount,
        long uncompressedBytes,
        long compressedBytes,
        int chunkCount
    ) {
    }
}
