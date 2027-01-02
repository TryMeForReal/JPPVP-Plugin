package com.jppvp.mc;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.Date;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.BanList;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;

public final class Main extends JavaPlugin implements Listener, TabCompleter {
    private static final Set<String> PVP_COMMANDS = Set.of("duel", "accept", "leave", "arena", "kit", "queue");
    private YamlConfiguration setSpawnConfig;
    private YamlConfiguration spawnConfig;
    private YamlConfiguration gmspConfig;
    private YamlConfiguration gmsrConfig;
    private YamlConfiguration gmadConfig;
    private YamlConfiguration gmcrConfig;
    private YamlConfiguration offendConfig;
    private YamlConfiguration pingConfig;
    private YamlConfiguration sfmodeConfig;
    private YamlConfiguration serverStatusConfig;
    private YamlConfiguration banData;
    private YamlConfiguration permissionData;
    private File permissionDataFile;
    private final Map<UUID, org.bukkit.permissions.PermissionAttachment> permissionAttachments = new HashMap<>();
    private File banDataFile;
    private final SecureRandom secureRandom = new SecureRandom();
    private static final String BAN_ID_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private final BanAnimation banAnimation = new BanAnimation(this);
    private final Map<String, GameMode> previousGameModes = new HashMap<>();
    private final Set<UUID> staffModePlayers = new HashSet<>();
    private final Map<UUID, Location> banLockedPlayers = new HashMap<>();
    private PvpService pvpService;
    private LegacyCommands legacyCommands;
    private ServerListMotd serverListMotd;
    private SpearSwapFixer spearSwapFixer;
    private ProjectilePhysics projectilePhysics;
    private CrystalOptimizer crystalOptimizer;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        normalizeNoGrayConfig(getConfig());
        saveConfig();
        loadCommandConfigs();
        // Attach this completer to every command declared in plugin.yml.
        for (String commandName : getDescription().getCommands().keySet()) {
            org.bukkit.command.PluginCommand pluginCommand = getCommand(commandName);
            if (pluginCommand != null) pluginCommand.setTabCompleter(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new UnknownCommandListener(this), this);
        serverListMotd = new ServerListMotd(this);
        pvpService = new PvpService(this);
        legacyCommands = new LegacyCommands(this);
        spearSwapFixer = new SpearSwapFixer(this);
        projectilePhysics = new ProjectilePhysics(this);
        crystalOptimizer = new CrystalOptimizer(this);
        getLogger().info("JPPVP has been enabled.");
    }

    @Override
    public void onDisable() {
        if (legacyCommands != null) legacyCommands.shutdown();
        if (pvpService != null) pvpService.shutdown();
        if (spearSwapFixer != null) spearSwapFixer.shutdown();
        if (crystalOptimizer != null) crystalOptimizer.shutdown();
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
        offendConfig = loadCommandConfig("offend");
        pingConfig = loadCommandConfig("ping");
        sfmodeConfig = loadCommandConfig("sfmode");
        serverStatusConfig = loadCommandConfig("serverstatus");
        banDataFile = new File(getDataFolder(), "data/bans.yml");
        File banDataDirectory = banDataFile.getParentFile();
        if (!banDataDirectory.exists() && !banDataDirectory.mkdirs()) {
            getLogger().severe("Could not create data directory.");
        }
        banData = YamlConfiguration.loadConfiguration(banDataFile);
        permissionDataFile = new File(getDataFolder(), "data/permissions.yml");
        permissionData = YamlConfiguration.loadConfiguration(permissionDataFile);
    }

    private YamlConfiguration loadCommandConfig(String name) {
        String resourcePath = "config/command/" + name + ".yml";
        File file = new File(new File(getDataFolder(), "config/command"), name + ".yml");
        if (!file.exists()) {
            saveResource(resourcePath, false);
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        if (normalizeNoGrayConfig(config)) {
            try { config.save(file); }
            catch (java.io.IOException exception) {
                getLogger().warning("Could not normalize legacy colors in " + file.getName() + ": " + exception.getMessage());
            }
        }
        return config;
    }

    private boolean normalizeNoGrayConfig(org.bukkit.configuration.file.FileConfiguration config) {
        boolean changed = false;
        for (String key : config.getKeys(true)) {
            if (!config.isString(key)) continue;
            String value = config.getString(key);
            if (value == null) continue;
            String normalized = value
                    .replace("&7", "&f").replace("&8", "&b")
                    .replace("§7", "§f").replace("§8", "§b")
                    .replace("<gray>", "<white>").replace("</gray>", "</white>")
                    .replace("<dark_gray>", "<aqua>").replace("</dark_gray>", "</aqua>")
                    .replace("#A2A9B5", "#FFFFFF").replace("#808080", "#FFFFFF")
                    .replace("#888888", "#FFFFFF").replace("#999999", "#FFFFFF")
                    .replace("GRAY_STAINED_GLASS_PANE", "BLACK_STAINED_GLASS_PANE");
            if (!normalized.equals(value)) {
                config.set(key, normalized);
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (pvpService != null && PVP_COMMANDS.contains(command.getName().toLowerCase(java.util.Locale.ROOT))) {
            return pvpService.onCommand(sender, command, label, args);
        }
        if (legacyCommands != null && legacyCommands.handles(command.getName())) {
            return legacyCommands.onCommand(sender, command.getName(), args);
        }
        if (command.getName().equalsIgnoreCase("fastercrystals")) return handleFasterCrystals(sender, args);
        if (command.getName().equalsIgnoreCase("sfmode")) return handleSfMode(sender, args);
        if (command.getName().equalsIgnoreCase("offend")) return handleOffend(sender, args);
        if (command.getName().equalsIgnoreCase("unoffend")) return handleUnoffend(sender, args);
        if (command.getName().equalsIgnoreCase("checkban")) return handleCheckBan(sender, args);
        if (command.getName().equalsIgnoreCase("ping")) return handlePing(sender, args);
        if (command.getName().equalsIgnoreCase("serverstatus")) return handleServerStatus(sender, args);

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

        if (args.length >= 1 && args[0].equalsIgnoreCase("perm")) {
            return handlePermissionCommand(sender, args);
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("jppvp.admin")) {
                sender.sendMessage(color(getConfig().getString(
                        "messages.no-permission", "&cYou do not have permission to do that.")));
                return true;
            }

            reloadConfig();
            normalizeNoGrayConfig(getConfig());
            saveConfig();
            if (spearSwapFixer != null) spearSwapFixer.reloadSettings();
            if (projectilePhysics != null) projectilePhysics.reloadSettings();
            if (crystalOptimizer != null) crystalOptimizer.reloadSettings();
            loadCommandConfigs();
            if (serverListMotd != null) serverListMotd.reload();
            if (legacyCommands != null) legacyCommands.reload();
            if (pvpService != null) pvpService.reload();
            sender.sendMessage(color(getConfig().getString(
                    "messages.config-reloaded", "&aJPPVP configuration reloaded.")));
            return true;
        }

        sender.sendMessage(ChatColor.WHITE + "JPPVP v" + getPluginMeta().getVersion());
        sender.sendMessage(ChatColor.WHITE + "Usage: /jppvp reload");
        return true;
    }



    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(java.util.Locale.ROOT);
        if (pvpService != null && PVP_COMMANDS.contains(name)) {
            return pvpService.onTabComplete(sender, command, alias, args);
        }
        if (legacyCommands != null && legacyCommands.handles(name)) {
            return legacyCommands.onTabComplete(sender, name, args);
        }
        java.util.List<String> choices = new java.util.ArrayList<>();
        if (name.equals("fastercrystals") && args.length == 1 && sender.hasPermission("jppvp.helper")) {
            choices.addAll(java.util.List.of("on", "off", "toggle", "status"));
        }
        if (name.equals("offend") && args.length == 2 && sender.hasPermission("jppvp.admin")) {
            if (offendConfig != null && offendConfig.isConfigurationSection("offenses")) {
                for (String key : Objects.requireNonNull(offendConfig.getConfigurationSection("offenses")).getKeys(false)) {
                    choices.add(key);
                }
            }
        }
        if (name.equals("jppvp")) {
            if (args.length == 1) choices.addAll(java.util.List.of("reload", "perm"));
            else if (args.length == 2 && args[0].equalsIgnoreCase("perm")) choices.addAll(java.util.List.of("set", "add", "remove"));
            else if (args.length == 3 && args[0].equalsIgnoreCase("perm")) {
                for (Player online : Bukkit.getOnlinePlayers()) choices.add(online.getName());
            } else if (args.length == 4 && args[0].equalsIgnoreCase("perm")) {
                choices.addAll(java.util.List.of("jppvp.owner", "jppvp.admin", "jppvp.mod", "jppvp.helper", "jppvp.media", "jppvp.plus", "jppvp.default"));
            }
        } else if (java.util.Set.of("ping", "msg", "unoffend", "checkban").contains(name)
                && args.length == 1) {
            for (Player online : Bukkit.getOnlinePlayers()) choices.add(online.getName());
        } else if (name.equals("offend") && args.length == 1 && sender.hasPermission("jppvp.admin")) {
            for (Player online : Bukkit.getOnlinePlayers()) choices.add(online.getName());
        }
        String input = args.length == 0 ? "" : args[args.length - 1].toLowerCase(java.util.Locale.ROOT);
        return choices.stream().filter(value -> value.toLowerCase(java.util.Locale.ROOT).startsWith(input)).sorted().toList();
    }


    private boolean handleFasterCrystals(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (!sender.hasPermission("jppvp.helper")) {
            sender.sendMessage(color("&cYou do not have permission to do that."));
            return true;
        }
        if (crystalOptimizer == null) {
            sender.sendMessage(color("&cFasterCrystals is unavailable."));
            return true;
        }

        String action = args.length == 0 ? "toggle" : args[0].toLowerCase(java.util.Locale.ROOT);
        boolean current = crystalOptimizer.isEnabledFor(player);
        switch (action) {
            case "on", "enable" -> {
                crystalOptimizer.setEnabledFor(player, true);
                sender.sendMessage(color("&aFasterCrystals enabled."));
            }
            case "off", "disable" -> {
                crystalOptimizer.setEnabledFor(player, false);
                sender.sendMessage(color("&cFasterCrystals disabled."));
            }
            case "toggle" -> {
                crystalOptimizer.setEnabledFor(player, !current);
                sender.sendMessage(color(!current ? "&aFasterCrystals enabled." : "&cFasterCrystals disabled."));
            }
            case "status" -> sender.sendMessage(color(current
                    ? "&aFasterCrystals is enabled." : "&cFasterCrystals is disabled."));
            default -> sender.sendMessage(color("&cUsage: /fastercrystals [on|off|toggle|status]"));
        }
        return true;
    }

    private boolean handlePermissionCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("jppvp.admin")) {
            sender.sendMessage(color("&cYou do not have permission to do that."));
            return true;
        }
        if (args.length != 4) {
            sender.sendMessage(color("&cUsage: /jppvp perm <set|add|remove> <player> <perm>"));
            return true;
        }
        String action = args[1].toLowerCase(java.util.Locale.ROOT);
        if (!Set.of("set", "add", "remove").contains(action)) {
            sender.sendMessage(color("&cUsage: /jppvp perm <set|add|remove> <player> <perm>"));
            return true;
        }
        String playerName = args[2];
        String permission = args[3].toLowerCase(java.util.Locale.ROOT);
        if (permission.isBlank() || permission.contains(" ")) {
            sender.sendMessage(color("&cInvalid permission node."));
            return true;
        }
        Player online = Bukkit.getPlayerExact(playerName);
        java.util.UUID uuid;
        String knownName;
        if (online != null) {
            uuid = online.getUniqueId();
            knownName = online.getName();
        } else {
            org.bukkit.OfflinePlayer offline = Bukkit.getOfflinePlayer(playerName);
            uuid = offline.getUniqueId();
            knownName = offline.getName() == null ? playerName : offline.getName();
        }
        String path = "players." + uuid.toString();
        java.util.List<String> nodes = new java.util.ArrayList<>(permissionData.getStringList(path + ".permissions"));
        switch (action) {
            case "set" -> { nodes.clear(); nodes.add(permission); }
            case "add" -> {
                if (!nodes.contains(permission)) nodes.add(permission);
                else { sender.sendMessage(color("&e" + knownName + " already has " + permission + ".")); return true; }
            }
            case "remove" -> {
                if (!nodes.remove(permission)) { sender.sendMessage(color("&e" + knownName + " does not have " + permission + ".")); return true; }
            }
            default -> { return true; }
        }
        permissionData.set(path + ".name", knownName);
        permissionData.set(path + ".permissions", nodes);
        try { permissionData.save(permissionDataFile); }
        catch (java.io.IOException exception) {
            sender.sendMessage(color("&cCould not save permissions."));
            getLogger().severe("Could not save permissions.yml: " + exception.getMessage());
            return true;
        }
        if (online != null) applyStoredPermissions(online);
        String verb = switch (action) { case "set" -> "Set"; case "add" -> "Added"; case "remove" -> "Removed"; default -> "Updated"; };
        sender.sendMessage(color("&a" + verb + " &f" + permission + " &afor &f" + knownName + "&a."));
        return true;
    }

    private void applyStoredPermissions(Player player) {
        if (permissionData == null) return;
        org.bukkit.permissions.PermissionAttachment previous = permissionAttachments.remove(player.getUniqueId());
        if (previous != null) player.removeAttachment(previous);
        org.bukkit.permissions.PermissionAttachment attachment = player.addAttachment(this);
        String path = "players." + player.getUniqueId() + ".permissions";
        for (String permission : permissionData.getStringList(path)) attachment.setPermission(permission, true);
        permissionAttachments.put(player.getUniqueId(), attachment);
        player.recalculatePermissions();
    }
    private boolean handleServerStatus(CommandSender sender, String[] args) {
        if (!sender.hasPermission("jppvp.helper")) {
            sender.sendMessage(message(serverStatusConfig, "messages.no-permission",
                    "&cYou do not have permission."));
            return true;
        }
        if (args.length != 0) {
            sender.sendMessage(color(serverStatusConfig.getString(
                    "messages.usage", "&cUsage: /serverstatus")));
            return true;
        }

        Runtime runtime = Runtime.getRuntime();
        long usedMemory = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L);
        long allocatedMemory = runtime.totalMemory() / (1024L * 1024L);
        long maxMemory = runtime.maxMemory() / (1024L * 1024L);
        long freeAllocatedMemory = runtime.freeMemory() / (1024L * 1024L);
        double memoryPercent = maxMemory > 0 ? usedMemory * 100.0 / maxMemory : 0.0;

        double[] tpsValues = Bukkit.getTPS();
        double tps1m = tpsValues.length > 0 ? Math.min(tpsValues[0], 20.0) : 0.0;
        double tps5m = tpsValues.length > 1 ? Math.min(tpsValues[1], 20.0) : 0.0;
        double tps15m = tpsValues.length > 2 ? Math.min(tpsValues[2], 20.0) : 0.0;
        double mspt = Bukkit.getAverageTickTime();

        long loadedChunks = 0L;
        long entityCount = 0L;
        java.util.List<String> worldDetails = new java.util.ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            int chunks = world.getLoadedChunks().length;
            int entities = world.getEntities().size();
            int worldPlayers = world.getPlayers().size();
            loadedChunks += chunks;
            entityCount += entities;
            worldDetails.add(color(serverStatusConfig.getString("messages.world-format",
                    "&f- &b{world}&f: &fPlayers &b{players}&f, Chunks &b{chunks}&f, Entities &b{entities}")
                    .replace("{world}", world.getName())
                    .replace("{players}", String.valueOf(worldPlayers))
                    .replace("{chunks}", String.valueOf(chunks))
                    .replace("{entities}", String.valueOf(entities))));
        }

        java.util.List<String> playerNames = new java.util.ArrayList<>();
        for (Player onlinePlayer : Bukkit.getOnlinePlayers()) {
            playerNames.add(onlinePlayer.getName());
        }
        String playerList = playerNames.isEmpty()
                ? serverStatusConfig.getString("messages.no-players", "&fNone")
                : String.join(", ", playerNames);

        String cpuUsage = "N/A";
        java.lang.management.OperatingSystemMXBean osBean =
                java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        if (osBean instanceof com.sun.management.OperatingSystemMXBean extendedOsBean) {
            double load = extendedOsBean.getCpuLoad();
            if (load >= 0.0) {
                cpuUsage = String.format(java.util.Locale.ROOT, "%.1f%%", load * 100.0);
            }
        }

        String serverName = serverStatusConfig.getString("settings.server-name", "JPPVP");
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("server-name", serverName);
        placeholders.put("software", Bukkit.getName());
        placeholders.put("software-version", Bukkit.getVersion());
        placeholders.put("minecraft", Bukkit.getMinecraftVersion());
        placeholders.put("java-version", System.getProperty("java.version", "Unknown"));
        placeholders.put("uptime", formatDuration(
                java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime()));
        placeholders.put("online", String.valueOf(Bukkit.getOnlinePlayers().size()));
        placeholders.put("max", String.valueOf(Bukkit.getMaxPlayers()));
        placeholders.put("player-list", playerList);
        placeholders.put("tps-1m", String.format(java.util.Locale.ROOT, "%.2f", tps1m));
        placeholders.put("tps-5m", String.format(java.util.Locale.ROOT, "%.2f", tps5m));
        placeholders.put("tps-15m", String.format(java.util.Locale.ROOT, "%.2f", tps15m));
        placeholders.put("mspt", String.format(java.util.Locale.ROOT, "%.2f", mspt));
        placeholders.put("cpu", cpuUsage);
        placeholders.put("used-memory", String.valueOf(usedMemory));
        placeholders.put("allocated-memory", String.valueOf(allocatedMemory));
        placeholders.put("max-memory", String.valueOf(maxMemory));
        placeholders.put("free-allocated-memory", String.valueOf(freeAllocatedMemory));
        placeholders.put("memory-percent", String.format(java.util.Locale.ROOT, "%.1f", memoryPercent));
        placeholders.put("worlds", String.valueOf(Bukkit.getWorlds().size()));
        placeholders.put("loaded-chunks", String.valueOf(loadedChunks));
        placeholders.put("entities", String.valueOf(entityCount));
        placeholders.put("world-details", String.join("\\n", worldDetails));

        java.util.List<String> lines = serverStatusConfig.getStringList("messages.status");
        if (lines.isEmpty()) {
            lines = java.util.List.of(
                    "&b&m----------------------------------------",
                    "&b&l{server-name} Server Status",
                    "&b&m----------------------------------------",
                    "&b&lGENERAL",
                    "&fServer: &b{software}",
                    "&fSoftware Version: &b{software-version}",
                    "&fMinecraft: &b{minecraft}",
                    "&fJava: &b{java-version}",
                    "&fUptime: &b{uptime}",
                    "&fPlayers: &b{online}&f/&b{max}",
                    "&fPlayer List: &b{player-list}",
                    "&b&m----------------------------------------",
                    "&b&lPERFORMANCE",
                    "&fTPS (1m): &a{tps-1m}",
                    "&fTPS (5m): &a{tps-5m}",
                    "&fTPS (15m): &a{tps-15m}",
                    "&fAverage MSPT: &a{mspt} ms",
                    "&fCPU Usage: &a{cpu}",
                    "&b&m----------------------------------------",
                    "&b&lMEMORY",
                    "&fUsed: &b{used-memory} MB",
                    "&fAllocated: &b{allocated-memory} MB",
                    "&fMaximum: &b{max-memory} MB",
                    "&fFree Allocated: &b{free-allocated-memory} MB",
                    "&fUsed / Maximum: &b{memory-percent}%",
                    "&b&m----------------------------------------",
                    "&b&lWORLDS",
                    "&fWorld Count: &b{worlds}",
                    "&fLoaded Chunks: &b{loaded-chunks}",
                    "&fEntities: &b{entities}",
                    "{world-details}",
                    "&b&m----------------------------------------"
            );
        }

        for (String line : lines) {
            String formatted = line;
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                formatted = formatted.replace("{" + entry.getKey() + "}", entry.getValue());
            }
            for (String outputLine : formatted.split("\\n", -1)) {
                sender.sendMessage(color(outputLine));
            }
        }
        return true;
    }

    private String formatDuration(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        long days = seconds / 86400L;
        seconds %= 86400L;
        long hours = seconds / 3600L;
        seconds %= 3600L;
        long minutes = seconds / 60L;
        seconds %= 60L;
        return days + "d " + hours + "h " + minutes + "m " + seconds + "s";
    }

    private boolean handlePing(CommandSender sender, String[] args) {
        if (args.length > 1) {
            sender.sendMessage(color(pingConfig.getString("messages.usage", "&cUsage: /ping [player]")));
            return true;
        }

        Player target;
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(message(pingConfig, "messages.player-only",
                        "&cThis command can only be used by a player."));
                return true;
            }
            target = player;
        } else {
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(color(pingConfig.getString("messages.player-not-found",
                        "&cPlayer not found or not online.")));
                return true;
            }
        }

        String text = pingConfig.getString("messages.ping", "&f{player} has {ping} ms.");
        text = text.replace("{player}", target.getName())
                .replace("{ping}", String.valueOf(target.getPing()));
        sender.sendMessage(color(text));
        return true;
    }

    private boolean handleSfMode(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(message(sfmodeConfig, "messages.player-only",
                    "&cThis command can only be used by a player."));
            return true;
        }
        if (!player.hasPermission("jppvp.helper")) {
            player.sendMessage(message(sfmodeConfig, "messages.no-permission", "&cYou do not have permission."));
            return true;
        }
        if (args.length != 0) {
            player.sendMessage(message(sfmodeConfig, "messages.usage", "&cUsage: /sfmode"));
            return true;
        }

        if (staffModePlayers.remove(player.getUniqueId())) {
            sendStaffModeStatus(player, "messages.disabled",
                    "&fStaff mode is off now on next login everything will be fine.");
        } else {
            staffModePlayers.add(player.getUniqueId());
            sendStaffModeStatus(player, "messages.enabled",
                    "&fStaff mode is on now on next login everything will be fine.");
        }
        return true;
    }

    private void sendStaffModeStatus(Player player, String path, String fallback) {
        String text = color(sfmodeConfig.getString(path, fallback));
        player.sendMessage("", text, "");
        player.sendActionBar(text);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        event.joinMessage(null);
        Player joined = event.getPlayer();
        applyStoredPermissions(joined);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            viewer.sendMessage(playerAnnouncement("+", joined, true));
        }
    }

    @EventHandler
    public void onBannedPlayerMove(PlayerMoveEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerInteract(PlayerInteractEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerConsume(PlayerItemConsumeEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerDrop(PlayerDropItemEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerSwapHands(PlayerSwapHandItemsEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerChangeSlot(PlayerItemHeldEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerBreakBlock(BlockBreakEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onBannedPlayerPlaceBlock(BlockPlaceEvent event) {
        if (banLockedPlayers.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        banLockedPlayers.remove(event.getPlayer().getUniqueId());
        Player quitting = event.getPlayer();
        event.quitMessage(null);
        if (!quitting.hasPermission("jppvp.silent")) {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                viewer.sendMessage(playerAnnouncement("-", quitting, false));
            }
        }
        staffModePlayers.remove(quitting.getUniqueId());
    }

    private net.kyori.adventure.text.Component playerAnnouncement(String symbol, Player player, boolean joining) {
        String format = joining ? "&a+ &r" : "&c- &r";
        net.kyori.adventure.text.Component prefix = net.kyori.adventure.text.Component.empty();
        String[] ranks = {"owner", "admin", "mod", "helper", "media", "plus"};
        String[] labels = {"OWNER", "ADMIN", "MOD", "HELPER", "📹️", "+"};
        String[] colors = {"#00A6FF", "#F74302", "#00FC88", "#00FCE7", "#FF00A9", "#1698FF"};
        for (int i = 0; i < ranks.length; i++) {
            if (player.hasPermission("jppvp." + ranks[i])) {
                prefix = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
                        .deserialize("<bold><" + colors[i] + ">" + labels[i] + " </" + colors[i] + "></bold>");
                break;
            }
        }
        return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                .deserialize(format)
                .append(prefix)
                .append(net.kyori.adventure.text.Component.text(player.getName(),
                        net.kyori.adventure.text.format.NamedTextColor.WHITE));
    }

    private String buildBanScreen(String reason, String timeLeft, String banId) {
        String title = offendConfig.getString("screen.title", "&c&lBanned");
        java.util.List<String> lines = offendConfig.getStringList("screen.lines");
        if (lines.isEmpty()) {
            lines = java.util.List.of(
                    "&cYou have been banned for {reason}.",
                    "",
                    "&fTime Left: {time-left}",
                    "",
                    "&fBan ID: {ban-id}",
                    "&fAppeal: {appeal}"
            );
        }
        StringBuilder screen = new StringBuilder(color(title));
        for (String line : lines) {
            screen.append("\n").append(color(line
                    .replace("{reason}", reason)
                    .replace("{time-left}", timeLeft)
                    .replace("{ban-id}", banId)
                    .replace("{appeal}", offendConfig.getString("ban.appeal", "dsc.gg/jppvp"))));
        }
        return screen.toString();
    }

    private boolean handleOffend(CommandSender sender, String[] args) {
        if (!sender.hasPermission("jppvp.admin")) {
            sender.sendMessage(message(offendConfig, "messages.no-permission", "&cYou do not have permission."));
            return true;
        }
        if (!(sender instanceof Player player) || !staffModePlayers.contains(player.getUniqueId())) {
            sender.sendMessage(message(offendConfig, "messages.staff-mode-required",
                    "&cYou must be in Staff Mode to use this command."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(message(offendConfig, "messages.usage", "&cUsage: /offend <player> <reason> <time|perm>"));
            return true;
        }

        String targetName = args[0];
        String durationText = args[args.length - 1];
        StringBuilder reasonBuilder = new StringBuilder();
        for (int i = 1; i < args.length - 1; i++) {
            if (reasonBuilder.length() > 0) reasonBuilder.append(' ');
            reasonBuilder.append(args[i]);
        }
        String requestedReason = reasonBuilder.toString();
        String offenseKey = requestedReason.toLowerCase(java.util.Locale.ROOT)
                .replace('-', '_').replace(' ', '_');
        String reason = offendConfig.getString("offenses." + offenseKey + ".reason");
        if (reason == null || reason.isBlank()) {
            reason = requestedReason;
        }
        Date expires = null;
        if (!durationText.equalsIgnoreCase("perm")) {
            long millis = parseDuration(durationText);
            if (millis <= 0) {
                sender.sendMessage(message(offendConfig, "messages.invalid-duration", "&cInvalid duration."));
                return true;
            }
            expires = new Date(System.currentTimeMillis() + millis);
        }

        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            targetName = target.getName();
        }

        String source = sender.getName();
        String banId = generateBanId();
        BanList nameBanList = Bukkit.getBanList(BanList.Type.NAME);
        try {
            nameBanList.addBan(targetName, reason, expires, source);
            if (nameBanList.getBanEntry(targetName) == null) {
                sender.sendMessage(color("&cBan registration failed. The player was not punished."));
                getLogger().severe("Failed to verify name ban entry for " + targetName + ".");
                return true;
            }
        } catch (RuntimeException exception) {
            sender.sendMessage(color("&cBan registration failed. The player was not punished."));
            getLogger().severe("Could not ban " + targetName + ": " + exception.getMessage());
            return true;
        }

        broadcastBanAnnouncement(targetName);

        String recordPath = "players." + targetName.toLowerCase(java.util.Locale.ROOT);
        banData.set(recordPath + ".player", targetName);
        banData.set(recordPath + ".reason", reason);
        banData.set(recordPath + ".ban-id", banId);
        banData.set(recordPath + ".expires-at", expires == null ? 0L : expires.getTime());
        banData.set(recordPath + ".banned-at", System.currentTimeMillis());
        saveBanData();

        // Send the punishment log at the exact moment the ban is applied.
        sender.sendMessage(color(offendConfig.getString(
                "messages.punishment-success", "&cPunishment executed with success. Offension: 1")));

        String timeLeft = expires == null
                ? "Permanent"
                : formatTimeLeft(expires.getTime() - System.currentTimeMillis());
        String detailMessage = offendConfig.getString(
                "messages.punishment-detail",
                "&cTemporarily banned player &r{player} &cfor &r{time-left}  &cwith reason: &rYou are temporarily banned for {reason}.");
        detailMessage = detailMessage
                .replace("{player}", targetName)
                .replace("{time-left}", timeLeft)
                .replace("{reason}", reason);
        String finalDetailMessage = detailMessage;
        Bukkit.getScheduler().runTaskLater(this,
                () -> sender.sendMessage(color(finalDetailMessage)), 20L);

        if (target != null) {
            String banScreen = buildBanScreen(reason, timeLeft, banId);
            banLockedPlayers.put(target.getUniqueId(), target.getLocation().clone());
            Runnable ensureDisconnected = () -> {
                if (target.isOnline()) target.kickPlayer(banScreen);
                banLockedPlayers.remove(target.getUniqueId());
            };
            Bukkit.getScheduler().runTaskLater(this, ensureDisconnected, 100L);
            try {
                banAnimation.play(target, ensureDisconnected);
            } catch (RuntimeException exception) {
                getLogger().warning("Ban animation failed for " + targetName
                        + "; disconnecting the already-banned player: " + exception.getMessage());
                ensureDisconnected.run();
            }
        }
        return true;
    }

    private void broadcastBanAnnouncement(String playerName) {
        net.kyori.adventure.text.Component announcement =
                net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand()
                        .deserialize("&f")
                        .append(net.kyori.adventure.text.Component.text(
                                playerName, net.kyori.adventure.text.format.NamedTextColor.WHITE))
                        .append(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                                .legacyAmpersand().deserialize(" was &cbanned &fby "))
                        .append(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
                                .deserialize("<gradient:#007DFC:#00E8FC><bold>JapanPVP</bold></gradient>"))
                        .append(net.kyori.adventure.text.Component.text("."));

        Bukkit.broadcast(announcement);
    }

    private boolean handleUnoffend(CommandSender sender, String[] args) {
        if (!sender.hasPermission("jppvp.admin")) {
            sender.sendMessage(message(offendConfig, "messages.no-permission", "&cYou do not have permission."));
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(message(offendConfig, "messages.unoffend-usage", "&cUsage: /unoffend <player>"));
            return true;
        }
        Bukkit.getBanList(BanList.Type.NAME).pardon(args[0]);
        banData.set("players." + args[0].toLowerCase(java.util.Locale.ROOT), null);
        saveBanData();
        sender.sendMessage(formattedMessage(offendConfig, "messages.unbanned",
                "&a{player} has been unbanned.", Map.of("player", args[0])));
        return true;
    }

    private boolean handleCheckBan(CommandSender sender, String[] args) {
        if (!sender.hasPermission("jppvp.helper")) {
            sender.sendMessage(message(offendConfig, "messages.no-permission", "&cYou do not have permission."));
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(message(offendConfig, "messages.checkban-usage", "&cUsage: /checkban <player>"));
            return true;
        }
        var entry = Bukkit.getBanList(BanList.Type.NAME).getBanEntry(args[0]);
        if (entry == null) {
            sender.sendMessage(message(offendConfig, "messages.not-banned", "&e" + args[0] + " is not banned."));
            return true;
        }
        String recordPath = "players." + args[0].toLowerCase(java.util.Locale.ROOT);
        String banId = banData.getString(recordPath + ".ban-id", "Unknown");
        sender.sendMessage(formattedMessage(offendConfig, "messages.ban-info",
                "&cBanned: {player} | Reason: {reason} | Expires: {expires} | Ban ID: {ban-id}",
                Map.of(
                        "player", args[0],
                        "reason", entry.getReason() == null ? "Unspecified" : entry.getReason(),
                        "expires", entry.getExpiration() == null ? "Never" : entry.getExpiration().toString(),
                        "ban-id", banId)));
        return true;
    }


    private String generateBanId() {
        String id;
        do {
            StringBuilder value = new StringBuilder("#");
            for (int i = 0; i < 8; i++) {
                value.append(BAN_ID_CHARS.charAt(secureRandom.nextInt(BAN_ID_CHARS.length())));
            }
            id = value.toString();
        } while (banIdExists(id));
        return id;
    }

    private boolean banIdExists(String id) {
        if (banData == null || !banData.isConfigurationSection("players")) return false;
        for (String key : Objects.requireNonNull(banData.getConfigurationSection("players")).getKeys(false)) {
            if (id.equalsIgnoreCase(banData.getString("players." + key + ".ban-id", ""))) return true;
        }
        return false;
    }

    private void saveBanData() {
        if (banData == null || banDataFile == null) return;
        try {
            banData.save(banDataFile);
        } catch (java.io.IOException exception) {
            getLogger().severe("Could not save ban data: " + exception.getMessage());
        }
    }

    private String formattedMessage(YamlConfiguration config, String path, String fallback,
                                    Map<String, String> placeholders) {
        String value = config.getString(path, fallback);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            value = value.replace("{" + entry.getKey() + "}", entry.getValue() == null ? "" : entry.getValue());
        }
        return color(value);
    }

    private String formatTimeLeft(long millis) {
        if (millis <= 0) return "0s";

        long seconds = (millis + 999L) / 1000L;
        long days = seconds / 86400L;
        seconds %= 86400L;
        long hours = seconds / 3600L;
        seconds %= 3600L;
        long minutes = seconds / 60L;
        seconds %= 60L;

        StringBuilder result = new StringBuilder();
        if (days > 0) result.append(days).append("d ");
        if (hours > 0) result.append(hours).append("h ");
        if (minutes > 0) result.append(minutes).append("m ");
        if (seconds > 0 || result.length() == 0) result.append(seconds).append("s");
        return result.toString().trim();
    }

    private long parseDuration(String input) {
        try {
            String value = input.toLowerCase();
            long amount = Long.parseLong(value.substring(0, value.length() - 1));
            return switch (value.charAt(value.length() - 1)) {
                case 's' -> TimeUnit.SECONDS.toMillis(amount);
                case 'm' -> TimeUnit.MINUTES.toMillis(amount);
                case 'h' -> TimeUnit.HOURS.toMillis(amount);
                case 'd' -> TimeUnit.DAYS.toMillis(amount);
                case 'w' -> TimeUnit.DAYS.toMillis(Math.multiplyExact(amount, 7));
                case 'y' -> TimeUnit.DAYS.toMillis(Math.multiplyExact(amount, 365));
                default -> -1L;
            };
        } catch (RuntimeException ex) {
            return -1L;
        }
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
        String text = config.getString(path, fallback);
        return color(text);
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message == null ? "" : message);
    }
}
