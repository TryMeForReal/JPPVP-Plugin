package com.jppvp.mc;

import java.io.File;
import java.util.Objects;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class Main extends JavaPlugin {
    private YamlConfiguration setSpawnConfig;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadCommandConfigs();
        getLogger().info("JPPVP has been enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("JPPVP has been disabled.");
    }

    private void loadCommandConfigs() {
        File directory = new File(getDataFolder(), "config/command");
        if (!directory.exists() && !directory.mkdirs()) {
            getLogger().severe("Could not create config/command directory.");
        }

        File file = new File(directory, "setspawn.yml");
        if (!file.exists()) {
            saveResource("config/command/setspawn.yml", false);
        }
        setSpawnConfig = YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("setspawn")) {
            return handleSetSpawn(sender);
        }

        if (!command.getName().equalsIgnoreCase("jppvp")) {
            return false;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("jppvp.admin")) {
                sender.sendMessage(color(getConfig().getString(
                        "messages.no-permission", "&cYou do not have permission to do that.")));
                return true;
            }

            reloadConfig();
            loadCommandConfigs();
            sender.sendMessage(color(getConfig().getString(
                    "messages.config-reloaded", "&aJPPVP configuration reloaded.")));
            return true;
        }

        sender.sendMessage(color(getConfig().getString("settings.prefix", "&8[&bJPPVP&8] "))
                + ChatColor.WHITE + "JPPVP v" + getPluginMeta().getVersion());
        sender.sendMessage(ChatColor.GRAY + "Usage: /jppvp reload");
        return true;
    }

    private boolean handleSetSpawn(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(message("messages.player-only",
                    "&cThis command can only be used by a player."));
            return true;
        }

        if (!player.hasPermission("jppvp.setspawn")) {
            player.sendMessage(message("messages.no-permission",
                    "&cYou do not have permission to do that."));
            return true;
        }

        Location location = player.getLocation();
        World world = Objects.requireNonNull(location.getWorld());

        world.setSpawnLocation(location);

        getConfig().set("spawn.world", world.getName());
        getConfig().set("spawn.x", location.getX());
        getConfig().set("spawn.y", location.getY());
        getConfig().set("spawn.z", location.getZ());
        getConfig().set("spawn.yaw", location.getYaw());
        getConfig().set("spawn.pitch", location.getPitch());
        saveConfig();

        player.sendMessage(message("messages.spawn-set", "&aSpawn location has been set."));
        return true;
    }

    private String message(String path, String fallback) {
        String prefix = setSpawnConfig.getString("settings.prefix", "&8[&bJPPVP&8] ");
        String text = setSpawnConfig.getString(path, fallback);
        return color(prefix + text);
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message == null ? "" : message);
    }
}
