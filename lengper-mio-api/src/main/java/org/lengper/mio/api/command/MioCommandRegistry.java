package org.lengper.mio.api.command;

import java.util.List;
import java.util.Objects;

/**
 * 零 Bukkit 依赖的声明式指令注册表（支持子命令、权限节点与 Tab 自动补全）。
 */
public interface MioCommandRegistry {

    void register(String pluginId, MioCommandDefinition definition);

    void unregisterAll(String pluginId);

    boolean dispatch(String senderName, boolean isOp, String commandLine);

    List<String> tabComplete(String senderName, boolean isOp, String commandLine);

    record MioCommandDefinition(
        String name,
        String permission,
        String description,
        MioCommandExecutor executor,
        MioTabCompleter tabCompleter
    ) {
        public MioCommandDefinition {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(executor, "executor");
        }
    }

    @FunctionalInterface
    interface MioCommandExecutor {
        boolean execute(String senderName, String[] args);
    }

    @FunctionalInterface
    interface MioTabCompleter {
        List<String> complete(String senderName, String[] args);
    }
}
