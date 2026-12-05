package org.lengper.server;

import com.destroystokyo.paper.util.VersionFetcher;
import io.papermc.paper.ServerBuildInfo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jspecify.annotations.NullMarked;
import org.lengper.mio.api.MioVersionGuard;

/**
 * LengPer 26.2 固定版本信息提供器（用于 {@code /version} 与 {@code /lengper version}）。
 */
@NullMarked
public final class LengPerVersionFetcher implements VersionFetcher {

    private static final ServerBuildInfo BUILD_INFO = ServerBuildInfo.buildInfo();

    @Override
    public long getCacheTime() {
        return 720000L;
    }

    @Override
    public Component getVersionMessage() {
        return Component.text()
            .append(Component.text("* LengPer ", NamedTextColor.AQUA))
            .append(Component.text("(Pinned Minecraft " + MioVersionGuard.PINNED_MC_VERSION + ", Leaf 26.2 Upstream)", NamedTextColor.GREEN))
            .append(Component.newline())
            .append(Component.text("* Mio Plugin Engine API v" + MioVersionGuard.MIO_API_VERSION
                + " | Build: " + BUILD_INFO.asString(ServerBuildInfo.StringRepresentation.VERSION_SIMPLE), NamedTextColor.GRAY))
            .build();
    }
}
