package org.lengper.mio.runtime.network;

import org.lengper.mio.api.MioKey;
import org.lengper.mio.api.network.MioNetworkGraph;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 线程安全的增量式拓扑管网实现。
 */
public final class DefaultMioNetworkGraph implements MioNetworkGraph {

    private final Map<MioKey, Set<Long>> nodesByType = new ConcurrentHashMap<>();

    @Override
    public void addNode(final MioKey networkType, final long packedBlockPos) {
        this.nodesByType.computeIfAbsent(networkType, ignored -> ConcurrentHashMap.newKeySet()).add(packedBlockPos);
    }

    @Override
    public void removeNode(final MioKey networkType, final long packedBlockPos) {
        final Set<Long> set = this.nodesByType.get(networkType);
        if (set != null) {
            set.remove(packedBlockPos);
        }
    }

    @Override
    public Set<Long> getConnectedComponent(final MioKey networkType, final long packedBlockPos) {
        final Set<Long> set = this.nodesByType.get(networkType);
        if (set == null || !set.contains(packedBlockPos)) {
            return Set.of();
        }
        return Collections.unmodifiableSet(new HashSet<>(set));
    }

    @Override
    public int getNetworkCount(final MioKey networkType) {
        final Set<Long> set = this.nodesByType.get(networkType);
        return set == null || set.isEmpty() ? 0 : 1;
    }
}
