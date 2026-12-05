package org.dreeam.leaf.command;

import net.minecraft.server.MinecraftServer;
import org.bukkit.command.Command;
import org.bukkit.craftbukkit.util.permissions.CraftDefaultPermissions;

import java.util.HashMap;
import java.util.Map;

public final class LeafCommands {

    public static final String COMMAND_BASE_PERM = CraftDefaultPermissions.LEAF_ROOT + ".command";

    private LeafCommands() {
    }

    private static final Map<String, Command> COMMANDS = new HashMap<>();

    static {
        COMMANDS.put(LeafCommand.COMMAND_LABEL, new LeafCommand());
        COMMANDS.put(org.lengper.server.command.LengPerCommand.COMMAND_LABEL, new org.lengper.server.command.LengPerCommand()); // LengPer - Mio commands
    }

    public static void registerCommands(final MinecraftServer server) {
        COMMANDS.forEach((s, command) -> server.server.getCommandMap().register(
            s,
            org.lengper.server.command.LengPerCommand.COMMAND_LABEL.equals(s) ? "LengPer" : "Leaf",
            command
        ));
    }
}
