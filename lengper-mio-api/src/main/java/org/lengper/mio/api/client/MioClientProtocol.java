package org.lengper.mio.api.client;

import org.lengper.mio.api.MioKey;

/**
 * LengPer 26.2 服务端 ↔ 纯自研 LengPer 客户端统一通讯协议常量。
 * <p>
 * 所有通道均严格控制单帧载荷不超过 {@link #MAX_CHUNK_BYTES}（24 KiB），完全兼容 Minecraft 26.2 CustomPayload 32 KiB 帧上限。
 */
public final class MioClientProtocol {

    public static final int PROTOCOL_VERSION = 1;
    public static final String PINNED_MC_VERSION = "26.2";

    /** 单片资产最大载荷（24 KiB，留出充分包头空间，适配 MC 26.2 网络通道限制） */
    public static final int MAX_CHUNK_BYTES = 24 * 1024;

    /** 进服客户端身份握手与版本/多核能力声明通道 */
    public static final MioKey CHANNEL_HANDSHAKE = MioKey.lengper("handshake");
    /** 服务端向客户端下发的声明式玩法包 + 资产内容寻址清单通道 */
    public static final MioKey CHANNEL_ASSET_MANIFEST = MioKey.lengper("asset_manifest");
    /** 客户端上报本地 CAS 缓存命中哈希 / 服务端增量分片推送资产包通道 */
    public static final MioKey CHANNEL_ASSET_CHUNK = MioKey.lengper("asset_chunk");
    /** 服务端向客户端实时推送 HUD 状态增量通道 */
    public static final MioKey CHANNEL_HUD_DELTA = MioKey.lengper("hud_delta");
    /** 客户端向服务端回报自定义按键触发通道 */
    public static final MioKey CHANNEL_KEYBIND_TRIGGER = MioKey.lengper("keybind_trigger");
    /** 服务端向客户端触发声明式粒子/音效/视觉特效通道 */
    public static final MioKey CHANNEL_FX_EMIT = MioKey.lengper("fx_emit");

    private MioClientProtocol() {
    }
}
