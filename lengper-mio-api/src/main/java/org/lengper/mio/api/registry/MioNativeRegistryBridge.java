package org.lengper.mio.api.registry;

import org.lengper.mio.api.MioKey;

/**
 * V0.1.1 原生注册表解冻与真方块/真物品/真实体注册桥接（插件端零 NMS 依赖）：
 * 在服务端 {@code PRE_BOOTSTRAP} / {@code REGISTER} 阶段自动解冻原版 {@code BuiltInRegistries}，
 * 将自定义方块、物品、实体与方块实体作为原生条目写入注册表并安全重冻结。
 */
public interface MioNativeRegistryBridge {

    /**
     * 解冻原版注册表以允许写入原生方块/物品/实体。
     */
    boolean unfreezeRegistries();

    /**
     * 将自定义方块作为原版真方块注册至 {@code BuiltInRegistries.BLOCK}（非伪造载体方块）。
     */
    boolean registerNativeBlock(MioBlockDefinition definition);

    /**
     * 将自定义物品作为原版真物品注册至 {@code BuiltInRegistries.ITEM}。
     */
    boolean registerNativeItem(MioItemDefinition definition);

    /**
     * 将自定义实体作为原版真实体注册至 {@code BuiltInRegistries.ENTITY_TYPE}。
     */
    boolean registerNativeEntity(MioEntityDefinition definition);

    /**
     * 查询指定键是否已作为原生条目写入原版注册表。
     */
    boolean isNativeRegistered(MioKey id);

    /**
     * 所有插件注册完成后安全重冻结原版注册表。
     */
    void refreezeRegistries();
}
