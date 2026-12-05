package org.lengper.mio.api.gui;

import org.lengper.mio.api.registry.MioPlayerRef;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 澪式机器/自定义容器界面管理器。
 */
public interface MioGuiManager {

    Optional<MioGuiSession> openGui(MioPlayerRef player, MioGuiDefinition definition, Map<String, Object> initialState);

    default Optional<MioGuiSession> openGui(final MioPlayerRef player, final MioGuiDefinition definition) {
        return openGui(player, definition, Map.of());
    }

    Optional<MioGuiSession> getActiveSession(UUID playerId);

    int activeSessionCount();
}
