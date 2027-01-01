package com.jppvp.mc;

import java.util.Locale;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.Sound;

public final class UnknownCommandListener implements Listener {
    private static final Component MESSAGE =
            Component.text("このコマンドは存在しません", NamedTextColor.RED);

    private final Plugin plugin;

    public UnknownCommandListener(Plugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        String commandLine = event.getMessage();
        if (commandLine == null || commandLine.length() < 2 || commandLine.charAt(0) != '/') {
            return;
        }

        String[] parts = commandLine.substring(1).trim().split("\\s+", 2);
        if (parts.length == 0 || parts[0].isBlank()) {
            return;
        }

        String label = parts[0].toLowerCase(Locale.ROOT);
        Command command = event.getPlayer().getServer().getCommandMap().getCommand(label);

        // Default-rank players without operator status may only use commands
        // registered by JPPVP. This also blocks vanilla namespaced commands
        // such as /minecraft:tp and commands supplied by other plugins.
        if (event.getPlayer().hasPermission("jppvp.default") && !event.getPlayer().isOp()) {
            if (command instanceof PluginIdentifiableCommand pluginCommand
                    && pluginCommand.getPlugin().equals(plugin)) {
                return;
            }
            deny(event);
            return;
        }

        // Preserve the unknown-command feedback for everyone else.
        if (command == null) {
            deny(event);
        }
    }

    private void deny(PlayerCommandPreprocessEvent event) {
        event.setCancelled(true);
        event.getPlayer().sendMessage(MESSAGE);
        event.getPlayer().sendActionBar(MESSAGE);
        event.getPlayer().playSound(
                event.getPlayer().getLocation(),
                Sound.ENTITY_VILLAGER_NO,
                1.0f,
                1.0f
        );
    }
}
