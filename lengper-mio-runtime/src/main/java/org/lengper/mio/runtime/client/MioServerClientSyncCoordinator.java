package org.lengper.mio.runtime.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.client.MioAssetManifest;
import org.lengper.mio.api.client.MioClientProtocol;
import org.lengper.mio.api.client.MioClientSyncBundle;
import org.lengper.mio.api.registry.MioPlayerRef;
import org.lengper.mio.runtime.LengPerMioEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务端 ↔ 纯自研 LengPer 客户端进服握手与增量资产热流协调器。
 * <p>
 * 全程非阻塞主线程：握手验证通过后下发声明式玩法包与 CAS 资产清单，接收客户端本地缓存哈希列表后
 * 使用 Java 25 虚拟线程异步按切片流式补发缺失资产包。
 */
public final class MioServerClientSyncCoordinator {

    private static final Logger LOGGER = LoggerFactory.getLogger("LengPer-ClientSync");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public record ConnectedClientInfo(
        UUID playerId,
        String playerName,
        String sessionToken,
        boolean authenticated,
        String clientVersion,
        int cpuCores,
        int workerThreads,
        boolean multiCoreEnabled,
        long joinedAtTick,
        int cacheHitBundles,
        int streamedBundles,
        long streamedBytes
    ) {
    }

    private static final class ClientSession {
        final MioPlayerRef player;
        final String sessionToken;
        final long joinedAtTick;
        volatile boolean authenticated;
        volatile String clientVersion = "unknown";
        volatile int cpuCores = 1;
        volatile int workerThreads = 1;
        volatile boolean multiCoreEnabled = false;
        final AtomicInteger cacheHitBundles = new AtomicInteger();
        final AtomicInteger streamedBundles = new AtomicInteger();
        final AtomicLong streamedBytes = new AtomicLong();

        ClientSession(final MioPlayerRef player, final String sessionToken, final long joinedAtTick) {
            this.player = player;
            this.sessionToken = sessionToken;
            this.joinedAtTick = joinedAtTick;
        }

        ConnectedClientInfo snapshot() {
            return new ConnectedClientInfo(
                this.player.uniqueId(),
                this.player.name(),
                this.sessionToken,
                this.authenticated,
                this.clientVersion,
                this.cpuCores,
                this.workerThreads,
                this.multiCoreEnabled,
                this.joinedAtTick,
                this.cacheHitBundles.get(),
                this.streamedBundles.get(),
                this.streamedBytes.get()
            );
        }
    }

    private final LengPerMioEngine engine;
    private final MioAssetStreamPacker assetPacker;
    private final DefaultMioClientGameplayRegistry gameplayRegistry;
    private final Map<UUID, ClientSession> sessions = new ConcurrentHashMap<>();
    private final ExecutorService streamExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean asyncStreaming = true;

    public MioServerClientSyncCoordinator(
        final LengPerMioEngine engine,
        final MioAssetStreamPacker assetPacker,
        final DefaultMioClientGameplayRegistry gameplayRegistry
    ) {
        this.engine = engine;
        this.assetPacker = assetPacker;
        this.gameplayRegistry = gameplayRegistry;
    }

    public void setAsyncStreaming(final boolean asyncStreaming) {
        this.asyncStreaming = asyncStreaming;
    }

    /**
     * 玩家进服：建立同步会话并下发 LengPer 客户端握手挑战帧。
     */
    public void onPlayerJoin(final MioPlayerRef player, final long currentTick, final boolean requireLengPerClient) {
        final String token = UUID.randomUUID().toString();
        final ClientSession session = new ClientSession(player, token, currentTick);
        this.sessions.put(player.uniqueId(), session);

        final Map<String, Object> challenge = new LinkedHashMap<>();
        challenge.put("type", "challenge");
        challenge.put("protocolVersion", MioClientProtocol.PROTOCOL_VERSION);
        challenge.put("mcVersion", MioVersionGuard.PINNED_MC_VERSION);
        challenge.put("serverCore", this.engine.getCoreName());
        challenge.put("sessionToken", token);
        challenge.put("requireClient", requireLengPerClient);
        player.sendCustomPayload(
            MioClientProtocol.CHANNEL_HANDSHAKE,
            GSON.toJson(challenge).getBytes(StandardCharsets.UTF_8)
        );
    }

    public void onPlayerQuit(final UUID playerId) {
        this.sessions.remove(playerId);
        this.gameplayRegistry.clearPlayerCooldowns(playerId);
    }

    /**
     * 收到客户端握手回执：校验协议版本、MC 26.2 版本与 sessionToken 后，立即下发声明式玩法包 + 资产清单。
     */
    public boolean handleHandshakeReply(final MioPlayerRef player, final byte[] payload) {
        final ClientSession session = this.sessions.get(player.uniqueId());
        if (session == null || payload == null || payload.length == 0) {
            return false;
        }
        try {
            final JsonObject obj = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
            final int proto = obj.has("protocolVersion") ? obj.get("protocolVersion").getAsInt() : -1;
            final String mcVer = obj.has("mcVersion") ? obj.get("mcVersion").getAsString() : "";
            final String token = obj.has("sessionToken") ? obj.get("sessionToken").getAsString() : "";
            if (proto != MioClientProtocol.PROTOCOL_VERSION
                || !MioVersionGuard.PINNED_MC_VERSION.equals(mcVer)
                || !session.sessionToken.equals(token)) {
                LOGGER.warn("Rejected LengPer client handshake from {} (proto={}, mc={}, tokenMatch={})",
                    player.name(), proto, mcVer, session.sessionToken.equals(token));
                return false;
            }
            session.authenticated = true;
            session.clientVersion = obj.has("clientVersion") ? obj.get("clientVersion").getAsString() : "1.0.0-26.2";
            session.cpuCores = obj.has("cpuCores") ? Math.max(1, obj.get("cpuCores").getAsInt()) : 1;
            session.workerThreads = obj.has("workerThreads") ? Math.max(1, obj.get("workerThreads").getAsInt()) : 1;
            session.multiCoreEnabled = obj.has("multiCoreEnabled") && obj.get("multiCoreEnabled").getAsBoolean();

            LOGGER.info("LengPer Client authenticated for {} (v{}, cores={}, workers={}, multiCore={})",
                player.name(), session.clientVersion, session.cpuCores, session.workerThreads, session.multiCoreEnabled);

            // Immediately push full declarative gameplay + CAS asset manifest bundle
            final MioClientSyncBundle syncBundle = this.engine.createClientSyncBundle(session.sessionToken);
            final byte[] bundleBytes = GSON.toJson(syncBundle).getBytes(StandardCharsets.UTF_8);
            player.sendCustomPayload(MioClientProtocol.CHANNEL_ASSET_MANIFEST, bundleBytes);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Malformed LengPer handshake reply from {}: {}", player.name(), t.getMessage());
            return false;
        }
    }

    /**
     * 收到客户端上报的本地 CAS 缓存哈希列表，仅增量流式发送客户端缺失的资产包分片。
     */
    public void handleAssetCacheReport(final MioPlayerRef player, final byte[] payload) {
        final ClientSession session = this.sessions.get(player.uniqueId());
        if (session == null || !session.authenticated || payload == null) {
            return;
        }
        try {
            final JsonObject obj = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
            final Set<String> clientHaveHashes = new HashSet<>();
            if (obj.has("haveHashes") && obj.get("haveHashes").isJsonArray()) {
                final JsonArray arr = obj.getAsJsonArray("haveHashes");
                for (final JsonElement el : arr) {
                    clientHaveHashes.add(el.getAsString());
                }
            }

            final MioAssetManifest manifest = this.assetPacker.getManifest();
            final List<MioAssetStreamPacker.PackedBundle> missingBundles = new ArrayList<>();
            int hits = 0;
            for (final MioAssetManifest.BundleEntry entry : manifest.bundles()) {
                if (clientHaveHashes.contains(entry.sha256())) {
                    hits++;
                } else {
                    this.assetPacker.getBundle(entry.sha256()).ifPresent(missingBundles::add);
                }
            }
            session.cacheHitBundles.set(hits);

            final Runnable streamTask = () -> {
                long sentBytes = 0L;
                for (final MioAssetStreamPacker.PackedBundle bundle : missingBundles) {
                    final List<byte[]> chunks = bundle.chunks();
                    for (int i = 0; i < chunks.size(); i++) {
                        final byte[] frame = MioAssetStreamPacker.encodeChunkFrame(
                            bundle.entry().sha256(), i, chunks.size(), chunks.get(i)
                        );
                        player.sendCustomPayload(MioClientProtocol.CHANNEL_ASSET_CHUNK, frame);
                        sentBytes += chunks.get(i).length;
                    }
                    session.streamedBundles.incrementAndGet();
                }
                session.streamedBytes.addAndGet(sentBytes);
                player.sendCustomPayload(
                    MioClientProtocol.CHANNEL_ASSET_CHUNK,
                    MioAssetStreamPacker.encodeStreamCompleteFrame(missingBundles.size())
                );
            };

            if (this.asyncStreaming) {
                this.streamExecutor.execute(streamTask);
            } else {
                streamTask.run();
            }
        } catch (Throwable t) {
            LOGGER.warn("Failed to process asset cache report from {}: {}", player.name(), t.getMessage());
        }
    }

    /**
     * 处理客户端上报的声明式按键触发事件。
     */
    public boolean handleKeybindTrigger(final MioPlayerRef player, final byte[] payload) {
        final ClientSession session = this.sessions.get(player.uniqueId());
        if (session == null || !session.authenticated || payload == null) {
            return false;
        }
        try {
            final JsonObject obj = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!obj.has("keybindId")) {
                return false;
            }
            final MioKey keybindId = MioKey.parse(obj.get("keybindId").getAsString());
            return this.gameplayRegistry.dispatchKeybindTrigger(player, keybindId);
        } catch (Throwable t) {
            LOGGER.warn("Malformed keybind trigger from {}: {}", player.name(), t.getMessage());
            return false;
        }
    }

    /**
     * 扫描超时未完成 LengPer 客户端握手的玩家列表（供强制客户端模式自动断开提示）。
     */
    public List<MioPlayerRef> findHandshakeTimeouts(final long currentTick, final int timeoutTicks) {
        if (timeoutTicks <= 0) {
            return List.of();
        }
        final List<MioPlayerRef> expired = new ArrayList<>();
        for (final ClientSession session : this.sessions.values()) {
            if (!session.authenticated && (currentTick - session.joinedAtTick) >= timeoutTicks) {
                expired.add(session.player);
            }
        }
        return expired;
    }

    public Optional<ConnectedClientInfo> getClientInfo(final UUID playerId) {
        final ClientSession s = this.sessions.get(playerId);
        return s == null ? Optional.empty() : Optional.of(s.snapshot());
    }

    public Collection<ConnectedClientInfo> getConnectedClients() {
        return this.sessions.values().stream().map(ClientSession::snapshot).toList();
    }

    public void shutdown() {
        this.sessions.clear();
        this.streamExecutor.shutdownNow();
    }
}
