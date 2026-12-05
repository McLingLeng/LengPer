package org.lengper.mio.api;

/**
 * 单个澪式插件实例的运行状态。
 */
public enum MioPluginState {
    DISCOVERED,
    LOADED,
    BOOTSTRAPPED,
    REGISTERED,
    ENABLED,
    DISABLED,
    FAILED
}
