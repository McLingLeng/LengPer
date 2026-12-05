package org.lengper.mio.api;

/**
 * LengPer 核心版本锁常量。
 * LengPer 固定锁定于 Minecraft 26.2（基于 Leaf 26.2 / Java 25）。
 */
public final class MioVersionGuard {

    public static final String CORE_NAME = "LengPer";
    public static final String PINNED_MC_VERSION = "26.2";
    public static final String MIO_API_VERSION = "1.0.0";
    public static final int REQUIRED_JAVA_FEATURE = 25;

    private MioVersionGuard() {
    }

    /**
     * 校验运行环境或插件目标版本是否兼容固定版本 26.2。
     */
    public static boolean isCompatibleMinecraftVersion(final String targetMcVersion) {
        if (targetMcVersion == null || targetMcVersion.isBlank() || "*".equals(targetMcVersion.trim())) {
            return true;
        }
        final String trimmed = targetMcVersion.trim();
        return PINNED_MC_VERSION.equals(trimmed)
            || trimmed.equals("26.2.x")
            || trimmed.equals("26.x");
    }

    /**
     * 强制断言当前服务端运行于 Minecraft 26.2。
     */
    public static void assertPinnedVersion(final String detectedMcVersion) {
        if (!PINNED_MC_VERSION.equals(detectedMcVersion)) {
            throw new IllegalStateException(
                "LengPer core is strictly pinned to Minecraft " + PINNED_MC_VERSION
                    + ", but detected server version: " + detectedMcVersion
            );
        }
    }
}
