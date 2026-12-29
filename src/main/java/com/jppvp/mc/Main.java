package com.jppvp.mc;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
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
    private YamlConfiguration gmspConfig;
    private YamlConfiguration gmsrConfig;
    private YamlConfiguration gmadConfig;
    private YamlConfiguration gmcrConfig;
    private final Map<String, GameMode> previousGameModes = new HashMap<>();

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
        gmspConfig = loadCommandConfig("gmsp");
        gmsrConfig = loadCommandConfig("gmsr");
        gmadConfig = loadCommandConfig("gmad");
        gmcrConfig = loadCommandConfig("gmcr");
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
        if (command.getName().equalsIgnoreCase("gmsp")) {
            return handleGameMode(sender, gmspConfig, GameMode.SPECTATOR, "Spectator", "gmsp");
        }

        if (command.getName().equalsIgnoreCase("gmsr")) {
            return handleGameMode(sender, gmsrConfig, GameMode.SURVIVAL, "Survival", "gmsr");
        }

        if (command.getName().equalsIgnoreCase("gmad")) {
            return handleGameMode(sender, gmadConfig, GameMode.ADVENTURE, "Adventure", "gmad");
        }

        if (command.getName().equalsIgnoreCase("gmcr")) {
            return handleGameMode(sender, gmcrConfig, GameMode.CREATIVE, "Creative", "gmcr");
        }

        if (command.getName().equalsIgnoreCase("setspawn")) {
            return handleSetSpawn(sender);
        }

        if (command.getName().equalsIgnoreCase("spawn")) {
            return handleTeleportToSpawn(sender, "spawn");
        }

        if (command.getName().equalsIgnoreCase("hub")) {
            return handleTeleportToSpawn(sender, "hub");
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

    private boolean handleGameMode(CommandSender sender, YamlConfiguration config, GameMode gameMode, String gameModeName, String commandName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(message(config, "messages.player-only",
                    "&cThis command can only be used by a player."));
            return true;
        }

        String key = player.getUniqueId() + ":" + commandName;
        GameMode currentMode = player.getGameMode();
        GameMode previousMode = previousGameModes.get(key);

        if (currentMode == gameMode && previousMode != null) {
            player.setGameMode(previousMode);
            previousGameModes.remove(key);
            player.sendMessage(message(config, "messages.restored",
                    "&aYour previous game mode has been restored."));
        } else {
            previousGameModes.put(key, currentMode);
            player.setGameMode(gameMode);
            player.sendMessage(message(config, "messages.changed",
                    "&aYour game mode has been changed to " + gameModeName + "."));
        }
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

    private boolean handleTeleportToSpawn(CommandSender sender, String commandName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(message(spawnConfig, "messages." + commandName + ".player-only",
                    "&cThis command can only be used by a player."));
            return true;
        }

        if (!getConfig().getBoolean("spawn.enabled", false)) {
            player.sendMessage(message(spawnConfig, "messages." + commandName + ".spawn-not-set",
                    "&cThe spawn location has not been set yet."));
            return true;
        }

        String worldName = getConfig().getString("spawn.world", "");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            player.sendMessage(message(spawnConfig, "messages." + commandName + ".world-not-found",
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
        player.sendMessage(message(spawnConfig, "messages." + commandName + ".teleported",
                commandName.equals("hub") ? "&aTeleported to hub." : "&aTeleported to spawn."));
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
