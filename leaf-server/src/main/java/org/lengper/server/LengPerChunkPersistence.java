package org.lengper.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioBlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LengPer 区块级持久化引擎：
 * 直接利用 Paper 原生 {@code Chunk#getPersistentDataContainer()} 将自定义方块（BlockEntity）身份与状态
 * 原子持久化进 Minecraft {@code .mca} 区域存档文件，彻底杜绝重启丢失数据。
 */
public final class LengPerChunkPersistence {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-Persistence");
    public static final NamespacedKey PDC_CHUNK_BLOCKS = new NamespacedKey("lengper", "mio_chunk_blocks");

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Type RECORD_LIST_TYPE = new TypeToken<List<StoredBlockRecord>>() {}.getType();

    public record ChunkCoord(String worldName, int chunkX, int chunkZ) {
        public static ChunkCoord of(final Chunk chunk) {
            return new ChunkCoord(chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
        }

        public static ChunkCoord fromBlockPos(final MioBlockPos pos) {
            return new ChunkCoord(pos.worldName(), pos.x() >> 4, pos.z() >> 4);
        }
    }

    public static final class StoredBlockRecord {
        public int x;
        public int y;
        public int z;
        public String blockId;
        public Map<String, Object> data;

        public StoredBlockRecord() {
        }

        public StoredBlockRecord(final int x, final int y, final int z, final String blockId, final Map<String, Object> data) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.blockId = blockId;
            this.data = data;
        }
    }

    private LengPerChunkPersistence() {
    }

    /**
     * 将单个区块内的全部澪式自定义方块及 BlockEntity 数据序列化写入 Chunk PDC。
     */
    public static void saveChunkBlocks(
        final Chunk chunk,
        final Map<MioBlockPos, LengPerMioHost.PlacedMioBlock> chunkBlocks
    ) {
        if (chunk == null) {
            return;
        }
        if (chunkBlocks == null || chunkBlocks.isEmpty()) {
            chunk.getPersistentDataContainer().remove(PDC_CHUNK_BLOCKS);
            return;
        }
        final List<StoredBlockRecord> records = new ArrayList<>(chunkBlocks.size());
        for (final Map.Entry<MioBlockPos, LengPerMioHost.PlacedMioBlock> entry : chunkBlocks.entrySet()) {
            final MioBlockPos pos = entry.getKey();
            final LengPerMioHost.PlacedMioBlock placed = entry.getValue();
            final Map<String, Object> sanitized = sanitizeForJson(placed.blockEntityData());
            records.add(new StoredBlockRecord(pos.x(), pos.y(), pos.z(), placed.blockId().asString(), sanitized));
        }
        final String json = GSON.toJson(records, RECORD_LIST_TYPE);
        chunk.getPersistentDataContainer().set(PDC_CHUNK_BLOCKS, PersistentDataType.STRING, json);
    }

    /**
     * 从 Chunk PDC 反序列化该区块内保存的全部澪式自定义方块。
     */
    public static Map<MioBlockPos, LengPerMioHost.PlacedMioBlock> loadChunkBlocks(final Chunk chunk) {
        final Map<MioBlockPos, LengPerMioHost.PlacedMioBlock> result = new LinkedHashMap<>();
        if (chunk == null) {
            return result;
        }
        final String json = chunk.getPersistentDataContainer().get(PDC_CHUNK_BLOCKS, PersistentDataType.STRING);
        if (json == null || json.isBlank()) {
            return result;
        }
        try {
            final List<StoredBlockRecord> records = GSON.fromJson(json, RECORD_LIST_TYPE);
            if (records == null) {
                return result;
            }
            final String worldName = chunk.getWorld().getName();
            for (final StoredBlockRecord rec : records) {
                if (rec == null || rec.blockId == null || rec.blockId.isBlank()) {
                    continue;
                }
                final MioBlockPos pos = new MioBlockPos(worldName, rec.x, rec.y, rec.z);
                final Map<String, Object> restoredData = new ConcurrentHashMap<>();
                if (rec.data != null) {
                    for (final Map.Entry<String, Object> e : rec.data.entrySet()) {
                        restoredData.put(e.getKey(), normalizeRestoredNumber(e.getValue()));
                    }
                }
                result.put(pos, new LengPerMioHost.PlacedMioBlock(MioKey.parse(rec.blockId), restoredData));
            }
        } catch (Throwable t) {
            LOGGER.error("Failed to deserialize Mio chunk blocks for {}:({}, {})",
                chunk.getWorld().getName(), chunk.getX(), chunk.getZ(), t);
        }
        return result;
    }

    /**
     * 将 JSON 序列化为字符串（供离线单测与跨区块迁移使用）。
     */
    public static String encodeRecords(final List<StoredBlockRecord> records) {
        return GSON.toJson(records, RECORD_LIST_TYPE);
    }

    /**
     * 从 JSON 字符串解码方块列表。
     */
    public static List<StoredBlockRecord> decodeRecords(final String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        final List<StoredBlockRecord> list = GSON.fromJson(json, RECORD_LIST_TYPE);
        return list == null ? List.of() : list;
    }

    public static Chunk resolveLoadedChunk(final World world, final MioBlockPos pos) {
        if (world == null) {
            return null;
        }
        final int cx = pos.x() >> 4;
        final int cz = pos.z() >> 4;
        return world.isChunkLoaded(cx, cz) ? world.getChunkAt(cx, cz) : null;
    }

    private static Map<String, Object> sanitizeForJson(final Map<String, Object> raw) {
        final Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (final Map.Entry<String, Object> e : raw.entrySet()) {
            final Object v = e.getValue();
            if (v instanceof String || v instanceof Number || v instanceof Boolean || v instanceof List<?> || v instanceof Map<?, ?>) {
                out.put(e.getKey(), v);
            }
        }
        return out;
    }

    /**
     * Gson 默认将 JSON 整数反序列化为 Double；若无小数部分则恢复为 Integer/Long，确保插件直接强制转型 int/long 不报错。
     */
    private static Object normalizeRestoredNumber(final Object value) {
        if (value instanceof Double d && Double.isFinite(d) && d == Math.rint(d)) {
            final long lv = d.longValue();
            if (lv >= Integer.MIN_VALUE && lv <= Integer.MAX_VALUE) {
                return (int) lv;
            }
            return lv;
        }
        return value;
    }
}
