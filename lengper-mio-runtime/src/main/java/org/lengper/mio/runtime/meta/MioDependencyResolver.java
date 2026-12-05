package org.lengper.mio.runtime.meta;

import org.lengper.mio.api.MioVersionGuard;
import org.lengper.mio.api.meta.MioDependency;
import org.lengper.mio.api.meta.MioManifest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * 澪式插件拓扑依赖解析器：
 * 1. 校验固定 MC 版本 26.2 兼容性；
 * 2. 校验冲突插件（conflicts）；
 * 3. 校验硬依赖与 SemVer 版本区间（同时支持 MIO / BUKKIT / ANY 三种依赖目标）；
 * 4. 基于 Kahn 算法计算确定性加载顺序并精准检测循环依赖。
 */
public final class MioDependencyResolver {

    public record ResolutionResult(
        List<String> loadOrder,
        Map<String, String> rejectedPlugins
    ) {
    }

    private MioDependencyResolver() {
    }

    public static ResolutionResult resolve(
        final Map<String, MioManifest> discovered,
        final Predicate<String> bukkitPluginChecker,
        final boolean strictMcVersionCheck
    ) {
        final Map<String, MioManifest> valid = new LinkedHashMap<>();
        final Map<String, String> rejected = new LinkedHashMap<>();

        // Pass 1: Minecraft 26.2 version lock validation
        for (final Map.Entry<String, MioManifest> entry : discovered.entrySet()) {
            final MioManifest manifest = entry.getValue();
            if (strictMcVersionCheck && !MioVersionGuard.isCompatibleMinecraftVersion(manifest.mcVersion())) {
                rejected.put(
                    manifest.id(),
                    "Incompatible Minecraft version '" + manifest.mcVersion()
                        + "' (LengPer is pinned to " + MioVersionGuard.PINNED_MC_VERSION + ")"
                );
            } else {
                valid.put(manifest.id(), manifest);
            }
        }

        // Pass 2: Conflicts & hard dependency validation (fixed-point loop so cascading failures are caught)
        boolean changed = true;
        while (changed) {
            changed = false;
            final List<String> toRemove = new ArrayList<>();
            for (final MioManifest manifest : valid.values()) {
                // Check conflicts
                for (final String conflictId : manifest.conflicts()) {
                    if (valid.containsKey(conflictId) || bukkitPluginChecker.test(conflictId)) {
                        rejected.put(manifest.id(), "Conflicts with installed plugin '" + conflictId + "'");
                        toRemove.add(manifest.id());
                        break;
                    }
                }
                if (toRemove.contains(manifest.id())) {
                    continue;
                }

                // Check dependencies
                for (final MioDependency dep : manifest.dependencies()) {
                    if (dep.optional()) {
                        continue;
                    }
                    final boolean satisfied = isDependencySatisfied(dep, valid, bukkitPluginChecker);
                    if (!satisfied) {
                        rejected.put(
                            manifest.id(),
                            "Missing required " + dep.target() + " dependency '" + dep.id()
                                + "' matching range '" + dep.versionRange() + "'"
                        );
                        toRemove.add(manifest.id());
                        break;
                    }
                }
            }
            for (final String rem : toRemove) {
                valid.remove(rem);
                changed = true;
            }
        }

        // Pass 3: Build directed precedence graph (edge A -> B means A must load before B)
        final Map<String, Set<String>> edges = new LinkedHashMap<>();
        final Map<String, Integer> inDegree = new LinkedHashMap<>();
        for (final String id : valid.keySet()) {
            edges.put(id, new LinkedHashSet<>());
            inDegree.put(id, 0);
        }

        for (final MioManifest manifest : valid.values()) {
            final String self = manifest.id();
            for (final MioDependency dep : manifest.dependencies()) {
                if (dep.target() != MioDependency.Target.BUKKIT && valid.containsKey(dep.id()) && !dep.id().equals(self)) {
                    if (edges.get(dep.id()).add(self)) {
                        inDegree.merge(self, 1, Integer::sum);
                    }
                }
            }
            for (final String afterId : manifest.loadAfter()) {
                if (valid.containsKey(afterId) && !afterId.equals(self)) {
                    if (edges.get(afterId).add(self)) {
                        inDegree.merge(self, 1, Integer::sum);
                    }
                }
            }
            for (final String beforeId : manifest.loadBefore()) {
                if (valid.containsKey(beforeId) && !beforeId.equals(self)) {
                    if (edges.get(self).add(beforeId)) {
                        inDegree.merge(beforeId, 1, Integer::sum);
                    }
                }
            }
        }

        // Deterministic Kahn's algorithm using sorted ready queue
        final TreeSet<String> ready = new TreeSet<>(Comparator.naturalOrder());
        for (final Map.Entry<String, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0) {
                ready.add(entry.getKey());
            }
        }

        final List<String> order = new ArrayList<>(valid.size());
        while (!ready.isEmpty()) {
            final String current = ready.pollFirst();
            order.add(current);
            for (final String next : edges.get(current)) {
                final int deg = inDegree.merge(next, -1, Integer::sum);
                if (deg == 0) {
                    ready.add(next);
                }
            }
        }

        // Any remaining nodes are part of a dependency cycle
        if (order.size() < valid.size()) {
            final Set<String> remaining = new LinkedHashSet<>(valid.keySet());
            remaining.removeAll(order);
            final String cycleDesc = describeCycle(remaining, edges);
            for (final String id : remaining) {
                rejected.put(id, "Circular dependency detected: " + cycleDesc);
            }
        }

        return new ResolutionResult(List.copyOf(order), Map.copyOf(rejected));
    }

    private static boolean isDependencySatisfied(
        final MioDependency dep,
        final Map<String, MioManifest> validMio,
        final Predicate<String> bukkitPluginChecker
    ) {
        final MioManifest mioDep = validMio.get(dep.id());
        final boolean mioMatch = mioDep != null && dep.versionRange().matches(mioDep.version());
        final boolean bukkitMatch = bukkitPluginChecker.test(dep.id());
        return switch (dep.target()) {
            case MIO -> mioMatch;
            case BUKKIT -> bukkitMatch;
            case ANY -> mioMatch || bukkitMatch;
        };
    }

    private static String describeCycle(final Set<String> nodes, final Map<String, Set<String>> edges) {
        final Deque<String> stack = new ArrayDeque<>();
        final Set<String> visited = new LinkedHashSet<>();
        for (final String start : nodes) {
            if (dfsCycle(start, nodes, edges, visited, stack)) {
                final List<String> path = new ArrayList<>(stack);
                return String.join(" -> ", path);
            }
        }
        return String.join(", ", nodes);
    }

    private static boolean dfsCycle(
        final String current,
        final Set<String> allowed,
        final Map<String, Set<String>> edges,
        final Set<String> visited,
        final Deque<String> path
    ) {
        if (path.contains(current)) {
            path.addLast(current);
            return true;
        }
        if (!visited.add(current)) {
            return false;
        }
        path.addLast(current);
        for (final String next : edges.getOrDefault(current, Set.of())) {
            if (allowed.contains(next) && dfsCycle(next, allowed, edges, visited, path)) {
                return true;
            }
        }
        path.removeLast();
        return false;
    }
}
