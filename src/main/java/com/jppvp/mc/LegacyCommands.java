package com.jppvp.mc;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;

final class LegacyCommands implements Listener {
    private static final Set<String> COMMANDS = Set.of(
            "gtp", "invsee", "gbroadcast", "vanish", "spectate",
            "check", "whereami", "reconnect", "discord", "help", "gsp", "msg", "reply"
    );

    private final JavaPlugin plugin;
    private final Map<UUID, ViewState> viewStates = new HashMap<>();
    private final Set<UUID> vanished = new HashSet<>();
    private final Map<UUID, UUID> lastMessaged = new HashMap<>();
    private YamlConfiguration reconnectConfig;

    private record ViewState(Location location, GameMode gameMode,
                             boolean allowFlight, boolean flying, UUID targetId) {}

    LegacyCommands(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    boolean handles(String name) {
        return COMMANDS.contains(name.toLowerCase(Locale.ROOT));
    }

    void reload() {
        File directory = new File(plugin.getDataFolder(), "config/command");
        if (!directory.exists()) directory.mkdirs();
        File file = new File(directory, "reconnect.yml");
        if (!file.exists()) {
            try {
                plugin.saveResource("config/command/reconnect.yml", false);
            } catch (IllegalArgumentException ignored) {
                try {
                    file.createNewFile();
                } catch (java.io.IOException exception) {
                    plugin.getLogger().severe("Could not create reconnect.yml: " + exception.getMessage());
                }
            }
        }
        reconnectConfig = YamlConfiguration.loadConfiguration(file);
    }

    boolean onCommand(CommandSender sender, String command, String[] args) {
        return switch (command.toLowerCase(Locale.ROOT)) {
            case "gtp" -> teleportToPlayer(sender, args);
            case "invsee" -> inspectInventory(sender, args);
            case "gbroadcast" -> broadcast(sender, args);
            case "vanish" -> toggleVanish(sender, args);
            case "spectate" -> spectate(sender, args, false);
            case "gsp" -> spectate(sender, args, true);
            case "check" -> checkPlayer(sender, args);
            case "whereami" -> whereAmI(sender, args);
            case "reconnect" -> reconnect(sender, args);
            case "discord" -> discord(sender, args);
            case "help" -> help(sender, args);
            case "msg" -> privateMessage(sender, args);
            case "reply" -> reply(sender, args);
            default -> false;
        };
    }

    private boolean require(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) return true;
        sender.sendMessage(color("&cYou do not have permission to do that."));
        return false;
    }

    private Player onlinePlayer(CommandSender sender, String name) {
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) sender.sendMessage(color("&cPlayer not found or not online."));
        return target;
    }

    private boolean teleportToPlayer(CommandSender sender, String[] args) {
        if (!require(sender, "jppvp.mod")) return true;
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(color("&cUsage: /gtp <player>"));
            return true;
        }
        Player target = onlinePlayer(sender, args[0]);
        if (target == null) return true;
        player.teleportAsync(target.getLocation());
        sender.sendMessage(color("&aTeleported to &f" + target.getName() + "&a."));
        return true;
    }

    private boolean inspectInventory(CommandSender sender, String[] args) {
        if (!require(sender, "jppvp.mod")) return true;
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(color("&cUsage: /invsee <player>"));
            return true;
        }
        Player target = onlinePlayer(sender, args[0]);
        if (target == null) return true;
        player.openInventory(target.getInventory());
        sender.sendMessage(color("&fViewing &f" + target.getName() + "&f's inventory."));
        return true;
    }

    private boolean broadcast(CommandSender sender, String[] args) {
        if (!require(sender, "jppvp.admin")) return true;
        if (args.length == 0) {
            sender.sendMessage(color("&cUsage: /gbroadcast <message>"));
            return true;
        }
        String message = String.join(" ", args);
        Bukkit.broadcastMessage(color("&b[&bJPPVP&b] &f" + message));
        return true;
    }

    private boolean toggleVanish(CommandSender sender, String[] args) {
        if (!require(sender, "jppvp.mod")) return true;
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length != 0) {
            sender.sendMessage(color("&cUsage: /vanish"));
            return true;
        }
        UUID id = player.getUniqueId();
        if (vanished.remove(id)) {
            for (Player viewer : Bukkit.getOnlinePlayers()) viewer.showPlayer(plugin, player);
            player.sendMessage(color("&aYou are now visible."));
        } else {
            vanished.add(id);
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!viewer.equals(player)) viewer.hidePlayer(plugin, player);
            }
            player.sendMessage(color("&aYou are now vanished."));
        }
        return true;
    }

    private boolean spectate(CommandSender sender, String[] args, boolean camera) {
        if (!require(sender, camera ? "jppvp.admin" : "jppvp.helper")) return true;
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("stop")) {
            ViewState state = viewStates.remove(player.getUniqueId());
            if (state == null) {
                player.sendMessage(color("&cYou are not spectating a player."));
            } else {
                restore(player, state);
            }
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage(color(camera ? "&cUsage: /gsp <player>|stop" : "&cUsage: /spectate <player>|stop"));
            return true;
        }
        Player target = onlinePlayer(sender, args[0]);
        if (target == null) return true;
        if (target.equals(player)) {
            sender.sendMessage(color("&cYou cannot spectate yourself."));
            return true;
        }
        if (viewStates.containsKey(player.getUniqueId())) {
            sender.sendMessage(color("&cUse /" + (camera ? "gsp" : "spectate") + " stop first."));
            return true;
        }
        ViewState state = new ViewState(player.getLocation().clone(), player.getGameMode(),
                player.getAllowFlight(), player.isFlying(), target.getUniqueId());
        viewStates.put(player.getUniqueId(), state);
        player.setGameMode(GameMode.SPECTATOR);
        if (camera) {
            player.setSpectatorTarget(target);
            player.sendMessage(color("&aNow viewing &f" + target.getName() + "&a's viewpoint. Use &f/gsp stop&a to return."));
        } else {
            player.teleportAsync(target.getLocation());
            player.sendMessage(color("&aNow spectating &f" + target.getName() + "&a. Use &f/spectate stop&a to return."));
        }
        return true;
    }

    private boolean checkPlayer(CommandSender sender, String[] args) {
        if (!require(sender, "jppvp.helper")) return true;
        if (args.length != 1) {
            sender.sendMessage(color("&cUsage: /check <player>"));
            return true;
        }
        Player target = onlinePlayer(sender, args[0]);
        if (target == null) return true;
        Location loc = target.getLocation();
        sender.sendMessage(color("&b&m--------------------------------"));
        sender.sendMessage(color("&bPlayer: &f" + target.getName()));
        sender.sendMessage(color("&bUUID: &f" + target.getUniqueId()));
        sender.sendMessage(color("&bPing: &f" + target.getPing() + " ms"));
        sender.sendMessage(color("&bGame Mode: &f" + target.getGameMode().name()));
        sender.sendMessage(color("&bHealth: &f" + String.format(Locale.ROOT, "%.1f", target.getHealth())));
        sender.sendMessage(color("&bWorld: &f" + loc.getWorld().getName()));
        sender.sendMessage(color("&bLocation: &f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()));
        sender.sendMessage(color("&b&m--------------------------------"));
        return true;
    }

    private boolean whereAmI(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length != 0) {
            sender.sendMessage(color("&cUsage: /whereami"));
            return true;
        }
        Location loc = player.getLocation();
        sender.sendMessage(color("&bWorld: &f" + loc.getWorld().getName()));
        sender.sendMessage(color("&bCoordinates: &f" + String.format(Locale.ROOT, "%.2f, %.2f, %.2f", loc.getX(), loc.getY(), loc.getZ())));
        sender.sendMessage(color("&bRotation: &f" + String.format(Locale.ROOT, "%.1f, %.1f", loc.getYaw(), loc.getPitch())));
        return true;
    }

    private boolean reconnect(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length != 0) {
            sender.sendMessage(color("&cUsage: /reconnect"));
            return true;
        }
        String host = reconnectConfig.getString("server-address", "").trim();
        int port = reconnectConfig.getInt("port", 25565);
        if (host.isEmpty() || port < 1 || port > 65535) {
            sender.sendMessage(color(reconnectConfig.getString("messages.not-configured",
                    "&cReconnect is not configured. Set server-address and port in config/command/reconnect.yml.")));
            return true;
        }
        player.sendMessage(color(reconnectConfig.getString("messages.connecting", "&aConnecting to the server...")));
        player.transfer(host, port);
        return true;
    }

    private boolean discord(CommandSender sender, String[] args) {
        if (args.length != 0) {
            sender.sendMessage(color("&cUsage: /discord"));
            return true;
        }
        String url = "https://dsc.gg/japanpvp";
        MiniMessage miniMessage = MiniMessage.miniMessage();
        sender.sendMessage(Component.empty());
        sender.sendMessage(miniMessage.deserialize(
                "<bold><gradient:#007DFC:#00E8FC>JapanPVP</gradient></bold> <white><#55FF55>Official</#55FF55> <blue>Discord</blue>!</white>"));
        sender.sendMessage(Component.text(url).clickEvent(ClickEvent.openUrl(url)));
        sender.sendMessage(Component.empty());
        return true;
    }


    private boolean help(CommandSender sender, String[] args) {
        if (args.length != 0) {
            sender.sendMessage(color("&cUsage: /help"));
            return true;
        }
        String url = "https://dsc.gg/japanpvp";
        sender.sendMessage(Component.empty());
        sender.sendMessage(MiniMessage.miniMessage().deserialize("Need help with something? Join the official <gradient:#007DFC:#00E8FC><bold>JapanPVP Discord</bold></gradient>!").clickEvent(ClickEvent.openUrl(url)));
        sender.sendMessage(Component.text(url).clickEvent(ClickEvent.openUrl(url)));
        sender.sendMessage(Component.empty());
        return true;
    }

    private boolean privateMessage(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(color("&cUsage: /msg <player> <message>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(color("&cPlayer not found or not online."));
            return true;
        }
        if (target.equals(player)) {
            sender.sendMessage(color("&cYou cannot message yourself."));
            return true;
        }
        String message = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        if (message.isBlank()) {
            sender.sendMessage(color("&cUsage: /msg <player> <message>"));
            return true;
        }
        player.sendMessage(color("&d&lTO &b» &f" + target.getName() + " &b» &f" + message));
        target.sendMessage(color("&d&lFROM &b» &f" + player.getName() + " &b» &f" + message));
        lastMessaged.put(player.getUniqueId(), target.getUniqueId());
        lastMessaged.put(target.getUniqueId(), player.getUniqueId());
        return true;
    }

    private boolean reply(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(color("&cThis command can only be used by a player."));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(color("&cUsage: /r <message>"));
            return true;
        }
        UUID targetId = lastMessaged.get(player.getUniqueId());
        Player target = targetId == null ? null : Bukkit.getPlayer(targetId);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(color("&cThere is no player to reply to."));
            return true;
        }
        String message = String.join(" ", args);
        player.sendMessage(color("&d&lTO &b» &f" + target.getName() + " &b» &f" + message));
        target.sendMessage(color("&d&lFROM &b» &f" + player.getName() + " &b» &f" + message));
        lastMessaged.put(player.getUniqueId(), target.getUniqueId());
        lastMessaged.put(target.getUniqueId(), player.getUniqueId());
        return true;
    }

    private void restore(Player player, ViewState state) {
        if (state == null) return;
        player.setSpectatorTarget(null);
        player.setGameMode(state.gameMode());
        player.setAllowFlight(state.allowFlight());
        if (state.allowFlight()) player.setFlying(state.flying());
        player.teleportAsync(state.location());
        player.sendMessage(color("&aYour previous view and game mode have been restored."));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joining = event.getPlayer();
        for (UUID id : vanished) {
            Player hidden = Bukkit.getPlayer(id);
            if (hidden != null && !hidden.equals(joining)) joining.hidePlayer(plugin, hidden);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        vanished.remove(id);
        lastMessaged.remove(id);
        lastMessaged.values().removeIf(targetId -> targetId.equals(id));
        viewStates.remove(id);
        for (Map.Entry<UUID, ViewState> entry : new HashMap<>(viewStates).entrySet()) {
            Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer != null && entry.getValue().targetId().equals(id)) {
                viewStates.remove(entry.getKey());
                restore(viewer, entry.getValue());
            }
        }
    }

    void shutdown() {
        for (UUID id : new HashSet<>(vanished)) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) for (Player viewer : Bukkit.getOnlinePlayers()) viewer.showPlayer(plugin, player);
        }
        vanished.clear();
        for (Map.Entry<UUID, ViewState> entry : new HashMap<>(viewStates).entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) restore(player, entry.getValue());
        }
        viewStates.clear();
    }

    java.util.List<String> onTabComplete(CommandSender sender, String command, String[] args) {
        if (args.length != 1) return java.util.Collections.emptyList();
        String input = args[0].toLowerCase(Locale.ROOT);
        if (command.equalsIgnoreCase("spectate") || command.equalsIgnoreCase("gsp")) {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!player.getName().equals(sender.getName())
                        && player.getName().toLowerCase(Locale.ROOT).startsWith(input)) names.add(player.getName());
            }
            if ("stop".startsWith(input)) names.add("stop");
            return names.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        }
        if (Set.of("gtp", "invsee", "check", "msg").contains(command.toLowerCase(Locale.ROOT))) {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(input)) names.add(player.getName());
            }
            return names.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        }
        return java.util.Collections.emptyList();
    }

    private String color(String value) {
        return ChatColor.translateAlternateColorCodes('&', value == null ? "" : value);
    }
}
