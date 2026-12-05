package org.lengper.mio.api.gui;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.registry.MioPlayerRef;

import java.util.Map;

/**
 * 玩家当前打开的澪式机器/自定义容器会话。
 */
public interface MioGuiSession {

    MioKey definitionId();

    MioPlayerRef viewer();

    Map<String, Object> state();

    void setSlot(int slot, MioGuiSlot guiSlot);

    void clearSlot(int slot);

    void refresh();

    void close();

    boolean isOpen();
}
