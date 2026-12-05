package org.lengper.mio.runtime.command;

import org.lengper.mio.api.command.MioCommandRegistry;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 零 Bukkit 依赖的指令注册与分发器。
 */
public final class DefaultMioCommandRegistry implements MioCommandRegistry {

    private final Map<String, MioCommandDefinition> commands = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> pluginOwnership = new ConcurrentHashMap<>();

    @Override
    public void register(final String pluginId, final MioCommandDefinition definition) {
        final String key = definition.name().toLowerCase(Locale.ROOT);
        this.commands.put(key, definition);
        this.pluginOwnership.computeIfAbsent(pluginId, ignored -> ConcurrentHashMap.newKeySet()).add(key);
    }

    @Override
    public void unregisterAll(final String pluginId) {
        final Set<String> owned = this.pluginOwnership.remove(pluginId);
        if (owned != null) {
            owned.forEach(this.commands::remove);
        }
    }

    @Override
    public boolean dispatch(final String senderName, final boolean isOp, final String commandLine) {
        final String trimmed = commandLine == null ? "" : commandLine.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        final String[] parts = trimmed.split("\\s+");
        final MioCommandDefinition def = this.commands.get(parts[0].toLowerCase(Locale.ROOT));
        if (def == null) {
            return false;
        }
        if (def.permission() != null && !def.permission().isEmpty() && !isOp) {
            return false;
        }
        final String[] args = parts.length > 1 ? Arrays.copyOfRange(parts, 1, parts.length) : new String[0];
        return def.executor().execute(senderName, args);
    }

    @Override
    public List<String> tabComplete(final String senderName, final boolean isOp, final String commandLine) {
        final String trimmed = commandLine == null ? "" : commandLine.trim();
        final String[] parts = trimmed.isEmpty() ? new String[]{""} : trimmed.split("\\s+", -1);
        if (parts.length <= 1) {
            final String prefix = parts[0].toLowerCase(Locale.ROOT);
            return this.commands.keySet().stream().filter(k -> k.startsWith(prefix)).sorted().toList();
        }
        final MioCommandDefinition def = this.commands.get(parts[0].toLowerCase(Locale.ROOT));
        if (def == null || def.tabCompleter() == null || (def.permission() != null && !def.permission().isEmpty() && !isOp)) {
            return List.of();
        }
        return def.tabCompleter().complete(senderName, Arrays.copyOfRange(parts, 1, parts.length));
    }
}
