package com.jppvp.mc;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class Main extends JavaPlugin {
    @Override
    public void onEnable() {
        saveDefaultConfig();
        getLogger().info("JPPVP has been enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("JPPVP has been disabled.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("jppvp")) return false;
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("jppvp.admin")) {
                sender.sendMessage(color(getConfig().getString("messages.no-permission", "&cYou do not have permission to do that.")));
                return true;
            }
            reloadConfig();
            sender.sendMessage(color(getConfig().getString("messages.config-reloaded", "&aJPPVP configuration reloaded.")));
            return true;
        }
        sender.sendMessage(color(getConfig().getString("settings.prefix", "&8[&bJPPVP&8] ")) + ChatColor.WHITE + "JPPVP v" + getPluginMeta().getVersion());
        sender.sendMessage(ChatColor.GRAY + "Usage: /jppvp reload");
        return true;
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message == null ? "" : message);
    }
}
