package com.jppvp.mc;

import java.io.File;
import java.util.Objects;

import org.bukkit.Bukkit;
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
    private YamlConfiguration spawnConfig;
    private YamlConfiguration hubConfig;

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

        setSpawnConfig = loadCommandConfig("setspawn");
        spawnConfig = loadCommandConfig("spawn");
        hubConfig = loadCommandConfig("hub");
    }

    private YamlConfiguration loadCommandConfig(String name) {
        String resourcePath = "config/command/" + name + ".yml";
        File file = new File(new File(getDataFolder(), "config/command"), name + ".yml");
        if (!file.exists()) {
            saveResource(resourcePath, false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("setspawn")) {
            return handleSetSpawn(sender);
        }

        if (command.getName().equalsIgnoreCase("spawn")) {
            return handleTeleportToSpawn(sender, spawnConfig);
        }

        if (command.getName().equalsIgnoreCase("hub")) {
            return handleTeleportToSpawn(sender, hubConfig);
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
            sender.sendMessage(message(setSpawnConfig, "messages.player-only",
                    "&cThis command can only be used by a player."));
            return true;
        }

        Location location = player.getLocation();
        World world = Objects.requireNonNull(location.getWorld());

        world.setSpawnLocation(location);

        getConfig().set("spawn.enabled", true);
        getConfig().set("spawn.world", world.getName());
        getConfig().set("spawn.x", location.getX());
        getConfig().set("spawn.y", location.getY());
        getConfig().set("spawn.z", location.getZ());
        getConfig().set("spawn.yaw", location.getYaw());
        getConfig().set("spawn.pitch", location.getPitch());
        saveConfig();

        player.sendMessage(message(setSpawnConfig, "messages.spawn-set",
                "&aSpawn location has been set."));
        return true;
    }

    private boolean handleTeleportToSpawn(CommandSender sender, YamlConfiguration commandConfig) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(message(commandConfig, "messages.player-only",
                    "&cThis command can only be used by a player."));
            return true;
        }

        if (!getConfig().getBoolean("spawn.enabled", false)) {
            player.sendMessage(message(commandConfig, "messages.spawn-not-set",
                    "&cThe spawn location has not been set yet."));
            return true;
        }

        String worldName = getConfig().getString("spawn.world", "");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            player.sendMessage(message(commandConfig, "messages.world-not-found",
                    "&cThe spawn world could not be found."));
            return true;
        }

        Location location = new Location(
                world,
                getConfig().getDouble("spawn.x", 0.00),
                getConfig().getDouble("spawn.y", 0.00),
                getConfig().getDouble("spawn.z", 0.00),
                (float) getConfig().getDouble("spawn.yaw", -90.00),
                (float) getConfig().getDouble("spawn.pitch", 0.00)
        );

        player.teleportAsync(location);
        player.sendMessage(message(commandConfig, "messages.teleported",
                "&aTeleported to spawn."));
        return true;
    }

    private String message(YamlConfiguration config, String path, String fallback) {
        String prefix = config.getString("settings.prefix", "&8[&bJPPVP&8] ");
        String text = config.getString(path, fallback);
        return color(prefix + text);
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message == null ? "" : message);
    }
}
