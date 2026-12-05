package org.lengper.mio.api.network;

import org.lengper.mio.api.MioKey;

import java.util.Set;

/**
 * 跨区块增量式拓扑管网接口（取代每 Tick BFS/DFS 搜路，实现 O(1) 能量/流体/气体/ME 路由）。
 */
public interface MioNetworkGraph {

    void addNode(MioKey networkType, long packedBlockPos);

    void removeNode(MioKey networkType, long packedBlockPos);

    Set<Long> getConnectedComponent(MioKey networkType, long packedBlockPos);

    int getNetworkCount(MioKey networkType);
}
