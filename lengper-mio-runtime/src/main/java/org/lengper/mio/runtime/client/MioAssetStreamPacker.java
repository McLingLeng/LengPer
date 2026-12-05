package org.lengper.mio.runtime.client;

import org.lengper.mio.api.MioPluginContainer;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.client.MioAssetManifest;
import org.lengper.mio.api.client.MioClientProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * LengPer 服务端多核资产打包与分片引擎：
 * <p>
 * 并行扫描每个已加载 {@code *.mio.jar} 内的 {@code assets/} 目录，以确定性排序 + 固定时间戳打包为标准 ZIP 并进行 GZIP 压缩，
 * 生成确定性 SHA-256 哈希与 {@code 24 KiB} 二进制分片缓存。玩家进服时只需比对哈希并异步流式补发缺失分片，零阻塞服务端主线程。
 */
public final class MioAssetStreamPacker {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-AssetPacker");

    public record PackedBundle(
        MioAssetManifest.BundleEntry entry,
        byte[] compressedBundleBytes,
        List<byte[]> chunks
    ) {
    }

    private final int maxChunkBytes;
    private final Map<String, PackedBundle> bundlesByHash = new ConcurrentHashMap<>();
    private volatile MioAssetManifest currentManifest = new MioAssetManifest(
        MioClientProtocol.PROTOCOL_VERSION,
        MioVersionGuard.PINNED_MC_VERSION,
        System.currentTimeMillis(),
        List.of()
    );

    public MioAssetStreamPacker() {
        this(MioClientProtocol.MAX_CHUNK_BYTES);
    }

    public MioAssetStreamPacker(final int maxChunkBytes) {
        this.maxChunkBytes = Math.max(1024, Math.min(MioClientProtocol.MAX_CHUNK_BYTES, maxChunkBytes));
    }

    /**
     * 多核并行重建所有已加载澪式插件的客户端资产流包（启动与 {@code /mio reload} 时触发）。
     */
    public MioAssetManifest rebuildFromContainers(final Collection<MioPluginContainer> containers) {
        final List<PackedBundle> packed = containers.parallelStream()
            .map(this::tryPackContainer)
            .flatMap(Optional::stream)
            .sorted(Comparator.comparing(b -> b.entry().pluginId()))
            .toList();

        this.bundlesByHash.clear();
        final List<MioAssetManifest.BundleEntry> entries = new ArrayList<>(packed.size());
        for (final PackedBundle bundle : packed) {
            this.bundlesByHash.put(bundle.entry().sha256(), bundle);
            entries.add(bundle.entry());
        }
        this.currentManifest = new MioAssetManifest(
            MioClientProtocol.PROTOCOL_VERSION,
            MioVersionGuard.PINNED_MC_VERSION,
            System.currentTimeMillis(),
            entries
        );
        if (!entries.isEmpty()) {
            final long totalCompressed = entries.stream().mapToLong(MioAssetManifest.BundleEntry::compressedBytes).sum();
            LOGGER.info("Packed {} Mio client asset bundles ({} bytes compressed) ready for streaming.",
                entries.size(), totalCompressed);
        }
        return this.currentManifest;
    }

    public MioAssetManifest getManifest() {
        return this.currentManifest;
    }

    public Optional<PackedBundle> getBundle(final String sha256) {
        return Optional.ofNullable(this.bundlesByHash.get(sha256));
    }

    /**
     * 编码单帧二进制资产切片：
     * {@code [u8 type=1][u16 hashLen][utf8 hash][i32 chunkIndex][i32 totalChunks][i32 payloadLen][bytes payload]}
     */
    public static byte[] encodeChunkFrame(
        final String sha256,
        final int chunkIndex,
        final int totalChunks,
        final byte[] chunkPayload
    ) {
        try {
            final byte[] hashBytes = sha256.getBytes(StandardCharsets.UTF_8);
            final ByteArrayOutputStream baos = new ByteArrayOutputStream(16 + hashBytes.length + chunkPayload.length);
            final DataOutputStream dos = new DataOutputStream(baos);
            dos.writeByte(1); // frame type: ASSET_CHUNK
            dos.writeShort(hashBytes.length);
            dos.write(hashBytes);
            dos.writeInt(chunkIndex);
            dos.writeInt(totalChunks);
            dos.writeInt(chunkPayload.length);
            dos.write(chunkPayload);
            dos.flush();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode asset chunk frame", e);
        }
    }

    /**
     * 编码所有缺失包流式传输完毕的结束信号帧：{@code [u8 type=2][i32 totalBundlesSent]}
     */
    public static byte[] encodeStreamCompleteFrame(final int bundlesSent) {
        try {
            final ByteArrayOutputStream baos = new ByteArrayOutputStream(8);
            final DataOutputStream dos = new DataOutputStream(baos);
            dos.writeByte(2); // frame type: STREAM_COMPLETE
            dos.writeInt(bundlesSent);
            dos.flush();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode stream complete frame", e);
        }
    }

    private Optional<PackedBundle> tryPackContainer(final MioPluginContainer container) {
        final Path jarPath = container.sourcePath();
        if (jarPath == null || !Files.isRegularFile(jarPath)) {
            return Optional.empty();
        }
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            final List<JarEntry> assetEntries = new ArrayList<>();
            final Enumeration<JarEntry> en = jar.entries();
            while (en.hasMoreElements()) {
                final JarEntry entry = en.nextElement();
                if (!entry.isDirectory() && entry.getName().startsWith("assets/")) {
                    assetEntries.add(entry);
                }
            }
            if (assetEntries.isEmpty()) {
                return Optional.empty();
            }
            // Deterministic order so SHA-256 is 100% reproducible across servers & restarts
            assetEntries.sort(Comparator.comparing(JarEntry::getName));

            long uncompressedSize = 0L;
            final ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
            try (ZipOutputStream zos = new ZipOutputStream(zipOut)) {
                for (final JarEntry entry : assetEntries) {
                    final ZipEntry ze = new ZipEntry(entry.getName());
                    ze.setTime(0L);
                    zos.putNextEntry(ze);
                    try (InputStream in = jar.getInputStream(entry)) {
                        final byte[] data = in.readAllBytes();
                        uncompressedSize += data.length;
                        zos.write(data);
                    }
                    zos.closeEntry();
                }
            }
            final byte[] rawZipBytes = zipOut.toByteArray();

            final ByteArrayOutputStream gzOut = new ByteArrayOutputStream();
            try (GZIPOutputStream gzos = new GZIPOutputStream(gzOut)) {
                gzos.write(rawZipBytes);
            }
            final byte[] compressedBytes = gzOut.toByteArray();
            final String sha256 = sha256Hex(compressedBytes);

            final List<byte[]> chunks = sliceBytes(compressedBytes, this.maxChunkBytes);
            final MioAssetManifest.BundleEntry meta = new MioAssetManifest.BundleEntry(
                container.id(),
                container.manifest().version().toString(),
                sha256,
                assetEntries.size(),
                uncompressedSize,
                compressedBytes.length,
                chunks.size()
            );
            return Optional.of(new PackedBundle(meta, compressedBytes, chunks));
        } catch (IOException e) {
            LOGGER.error("Failed to pack client assets for Mio plugin '{}'", container.id(), e);
            return Optional.empty();
        }
    }

    private static List<byte[]> sliceBytes(final byte[] data, final int chunkSize) {
        if (data.length == 0) {
            return List.of(new byte[0]);
        }
        final int count = (data.length + chunkSize - 1) / chunkSize;
        final List<byte[]> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            final int start = i * chunkSize;
            final int len = Math.min(chunkSize, data.length - start);
            final byte[] slice = new byte[len];
            System.arraycopy(data, start, slice, 0, len);
            out.add(slice);
        }
        return List.copyOf(out);
    }

    public static String sha256Hex(final byte[] bytes) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
