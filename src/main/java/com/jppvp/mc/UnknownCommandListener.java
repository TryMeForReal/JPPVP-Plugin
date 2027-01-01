package com.jppvp.mc;

import java.util.Locale;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

public final class UnknownCommandListener implements Listener {
    private static final Component MESSAGE =
            Component.text("このコマンドは存在しません", NamedTextColor.RED);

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
        if (event.getPlayer().getServer().getCommandMap().getCommand(label) != null) {
            return;
        }

        event.setCancelled(true);
        event.getPlayer().sendMessage(MESSAGE);
        event.getPlayer().sendActionBar(MESSAGE);
    }
}
