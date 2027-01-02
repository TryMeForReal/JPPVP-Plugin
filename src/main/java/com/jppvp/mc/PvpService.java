package com.jppvp.mc;

import java.io.File;
import java.io.IOException;
import java.time.ZoneId;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.UseCooldown;
import io.papermc.paper.datacomponent.item.consumable.ConsumeEffect;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Block;
import org.bukkit.potion.PotionType;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;


public final class PvpService implements Listener, CommandExecutor, TabCompleter {
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final ZoneId TOKYO_ZONE = ZoneId.of("Asia/Tokyo");
    private static final DateTimeFormatter TOKYO_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter TOKYO_DATE_FORMAT = DateTimeFormatter.ofPattern("MM/dd HH:mm");
    private static final Set<String> SUPPORTED_KITS = Set.of(
            "sword", "axe", "pot", "nethop", "smp", "uhc", "mace", "vanilla");
    private final JavaPlugin plugin;
    private final AdminKitroom adminKitroom;
    private final Map<UUID, PendingDuel> pending = new HashMap<>();
    private final Map<UUID, Match> matches = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, org.bukkit.scheduler.BukkitTask> disconnectTasks = new HashMap<>();
    private final Map<String, LinkedHashSet<UUID>> duelQueues = new LinkedHashMap<>();
    private static final String QUEUE_MENU_TITLE = "ᴅᴜᴇʟ Qᴜᴇᴜᴇ";
    private static final String QUEUE_ITEM_NAME = ChatColor.translateAlternateColorCodes('&', "&r&bDuel Queue");
    private final Map<UUID, String> editors = new HashMap<>();
    private final Map<UUID, ItemStack[]> pagedEditorLayouts = new HashMap<>();
    private final Map<UUID, Integer> pagedEditorPages = new HashMap<>();
    private static final int[] PAGED_EDITOR_SLOTS = {1, 2, 3, 5, 6, 7};
    private final Map<UUID, Location> arenaPos1 = new HashMap<>(), arenaPos2 = new HashMap<>();
    private final Set<String> busyArenas = new HashSet<>();
    private final File arenasFile, kitsDirectory, kitsConfigFile, playerKitsFile, playerStateFile, playerStatsFile, scoreboardFile;
    private final Map<UUID, Scoreboard> sidebars = new HashMap<>();
    private YamlConfiguration arenas, kitsConfig, playerKits, playerState, playerStats, scoreboardConfig;
    private final Map<String, YamlConfiguration> defaultKits = new TreeMap<>();
    private final Map<String, ItemStack[]> defaultKitLayouts = new HashMap<>();

    private record PendingDuel(UUID sender, UUID target, String kit, int firstTo, long expiresAt) {}
    private static final class Match {
        final UUID first, second;
        final String format, kit, arena;
        final Location firstSpawn, secondSpawn;
        final int firstTo;
        final String snapshotFile;
        int countdownId;
        boolean finished;
        boolean roundResolving;
        final long startedAt;
        int firstScore, secondScore;
        Match(UUID first, UUID second, String format, String kit, String arena,
              Location firstSpawn, Location secondSpawn, int firstTo, String snapshotFile) {
            this.first=first; this.second=second; this.format=format; this.kit=kit; this.arena=arena;
            this.firstSpawn=firstSpawn; this.secondSpawn=secondSpawn; this.firstTo=firstTo; this.snapshotFile=snapshotFile;
            this.startedAt=System.currentTimeMillis();
        }
        UUID opponent(UUID id) { return first.equals(id) ? second : first; }
    }

    public PvpService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.adminKitroom = new AdminKitroom(plugin);
        arenasFile = new File(plugin.getDataFolder(), "arenas.yml");
        kitsDirectory = new File(plugin.getDataFolder(), "config/kits/default");
        kitsConfigFile = new File(plugin.getDataFolder(), "config/kits.yml");
        playerKitsFile = new File(plugin.getDataFolder(), "data/player-kits.yml");
        playerStateFile = new File(plugin.getDataFolder(), "data/player-state.yml");
        playerStatsFile = new File(plugin.getDataFolder(), "data/player-stats.yml");
        scoreboardFile = new File(plugin.getDataFolder(), "config/scoreboard.yml");
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::expireChallenges, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::updateDuelActionBars, 1L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::updateSidebars, 20L, 20L);
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        File data = new File(plugin.getDataFolder(), "data");
        if (!data.exists()) data.mkdirs();
        if (!kitsDirectory.exists() && !kitsDirectory.mkdirs()) {
            plugin.getLogger().severe("Could not create config/kits/default directory.");
        }
        File configDirectory = new File(plugin.getDataFolder(), "config");
        if (!configDirectory.exists()) configDirectory.mkdirs();
        if (!scoreboardFile.exists()) plugin.saveResource("config/scoreboard.yml", false);
        if (!kitsConfigFile.exists()) plugin.saveResource("config/kits.yml", false);
        arenas = YamlConfiguration.loadConfiguration(arenasFile);
        kitsConfig = YamlConfiguration.loadConfiguration(kitsConfigFile);
        normalizeNoGrayConfig(kitsConfig, kitsConfigFile);
        loadDefaultKits();
        playerKits = YamlConfiguration.loadConfiguration(playerKitsFile);
        playerState = YamlConfiguration.loadConfiguration(playerStateFile);
        playerStats = YamlConfiguration.loadConfiguration(playerStatsFile);
        scoreboardConfig = YamlConfiguration.loadConfiguration(scoreboardFile);
        normalizeNoGrayConfig(scoreboardConfig, scoreboardFile);
    }

    private void normalizeNoGrayConfig(YamlConfiguration config, File file) {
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
        if (changed) save(config, file);
    }

    /** Loads the eight supported default kits from config/kits/default. */
    private void loadDefaultKits() {
        defaultKits.clear();
        defaultKitLayouts.clear();
        installBundledDefaultKits();
        File[] files = kitsDirectory.listFiles((dir, name) ->
                name.toLowerCase(Locale.ROOT).endsWith(".yml")
                || name.toLowerCase(Locale.ROOT).endsWith(".yaml"));
        if (files == null) return;
        for (File file : files) {
            String filename = file.getName();
            String kitName = filename.substring(0, filename.lastIndexOf('.')).toLowerCase(Locale.ROOT);
            if (!SUPPORTED_KITS.contains(kitName)) continue;
            YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
            normalizeNoGrayConfig(config, file);
            if (config.getMapList("items").isEmpty() && config.getMapList("armor").isEmpty()
                    && !config.contains("offhand")) {
                plugin.getLogger().warning("Default kit '" + kitName + "' has no items, armor, or offhand configured.");
            }
            defaultKits.put(kitName, config);
            defaultKitLayouts.put(kitName, buildDefaultLayout(config));
        }
        plugin.getLogger().info("Loaded " + defaultKits.size() + " default kit(s) from config/kits/default.");
    }

    /** Copies bundled defaults into the data folder without overwriting server edits. */
    private void installBundledDefaultKits() {
        for (String name : SUPPORTED_KITS) {
            File target = new File(kitsDirectory, name + ".yml");
            if (target.exists()) continue;
            String resource = "config/kits/default/" + name + ".yml";
            try {
                plugin.saveResource(resource, false);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().severe("Missing bundled default kit resource: " + resource);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        return switch (name) {
            case "duel" -> duel(sender, args);
            case "accept" -> accept(sender, args);
            case "leave" -> leave(sender, args);
            case "arena" -> arena(sender, args);
            case "kit" -> kit(sender, args);
            case "queue" -> queueCommand(sender, args);
            default -> false;
        };
    }

    private boolean duel(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) return tell(sender, "&cPlayers only.");
        if (args.length < 1 || args.length > 3) return tell(sender, "&cUsage: /duel <player> [kit] [first-to]");
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) return tell(sender, "&cThat player is not online.");
        if (target.equals(player)) return tell(sender, "&cYou cannot duel yourself.");
        if (isBusy(player.getUniqueId()) || isBusy(target.getUniqueId())) return tell(sender, "&cOne of you is already busy.");
        String kit = args.length >= 2 ? normalizeKit(args[1]) : "sword";
        if (!defaultKits.containsKey(kit)) return tell(sender, "&cUnknown kit. Use /kit list.");
        int firstTo = defaultFirstTo(kit);
        if (args.length == 3) {
            try { firstTo = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { return tell(sender, "&cFirst-to must be a number."); }
            if (firstTo < 1 || firstTo > 5) return tell(sender, "&cFirst-to must be between 1 and 5.");
        }
        if (pending.containsKey(target.getUniqueId())) return tell(sender, "&cThat player already has a pending duel request.");
        pending.put(target.getUniqueId(), new PendingDuel(player.getUniqueId(), target.getUniqueId(), kit, firstTo, System.currentTimeMillis()+30000L));
        tell(player, "&aDuel request sent to &f" + target.getName() + "&a. Kit: &f" + kit + "&a, first to &f" + firstTo + "&a.");
        tell(target, "&b" + player.getName() + " &fchallenged you to a duel. Kit: &f" + kit + "&f, first to &f" + firstTo + "&f. Type &f/accept &fwithin 30 seconds.");
        return true;
    }

    private boolean accept(CommandSender sender, String[] args) {
        if (!(sender instanceof Player target)) return tell(sender, "&cPlayers only.");
        PendingDuel request = pending.remove(target.getUniqueId());
        if (request == null || request.expiresAt() < System.currentTimeMillis()) return tell(target, "&cYou have no pending duel request.");
        Player challenger = Bukkit.getPlayer(request.sender());
        if (challenger == null || !challenger.isOnline()) return tell(target, "&cThe challenger is no longer online.");
        if (isBusy(challenger.getUniqueId()) || isBusy(target.getUniqueId())) return tell(target, "&cOne of you is already busy.");
        return startMatch(challenger, target, request.kit(), request.firstTo());
    }

    private boolean startMatch(Player first, Player second, String kit, int firstTo) {
        ArenaChoice choice = findFreeArena("duel", kit);
        if (choice == null) {
            tell(first, "&cNo free arena is configured for kit &f" + kit + "&c.");
            tell(second, "&cNo free arena is configured for kit &f" + kit + "&c.");
            return true;
        }
        Match match = new Match(first.getUniqueId(), second.getUniqueId(), "duel", kit, choice.name(),
                choice.spawn1(), choice.spawn2(), firstTo, choice.snapshotFile());
        saveSnapshot(first);
        saveSnapshot(second);
        matches.put(first.getUniqueId(), match);
        matches.put(second.getUniqueId(), match);
        busyArenas.add(choice.key());
        prepareForRound(first, match.firstSpawn);
        prepareForRound(second, match.secondSpawn);
        giveKit(first, kit);
        giveKit(second, kit);
        startRoundCountdown(match);
        return true;
    }

    private boolean queueCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) return tell(sender, "&cPlayers only.");
        if (args.length == 1 && args[0].equalsIgnoreCase("leave")) {
            boolean removed = removeFromQueue(player.getUniqueId());
            return tell(player, removed ? "&eYou left the Duel Queue." : "&cYou are not in a queue.");
        }
        if (args.length != 0) return tell(player, "&cUsage: /queue [leave]");
        openQueueMenu(player);
        return true;
    }

    private void openQueueMenu(Player player) {
        if (isBusy(player.getUniqueId())) { tell(player, "&cYou cannot join the queue while busy."); return; }
        Inventory inventory = Bukkit.createInventory(null, 45, QUEUE_MENU_TITLE);
        ItemStack blackPane = menuPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack bluePane = menuPane(Material.BLUE_STAINED_GLASS_PANE);
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, blackPane.clone());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            int row = slot / 9, column = slot % 9;
            if (row == 0 || row == 2 || (row >= 1 && row <= 3 && (column == 0 || column == 8))) {
                inventory.setItem(slot, bluePane.clone());
            }
        }
        addQueueMenuItem(inventory, 10, Material.DIAMOND_SWORD, "Sword", "sword");
        addQueueMenuItem(inventory, 12, Material.DIAMOND_AXE, "Axe", "axe");
        addQueueMenuItem(inventory, 14, Material.POTION, "DiaPot", "pot");
        addQueueMenuItem(inventory, 16, Material.NETHERITE_HELMET, "NethOP", "nethop");
        addQueueMenuItem(inventory, 28, Material.ENDER_PEARL, "SMP", "smp");
        addQueueMenuItem(inventory, 30, Material.ENCHANTED_GOLDEN_APPLE, "UHC", "uhc");
        addQueueMenuItem(inventory, 32, Material.MACE, "Mace", "mace");
        addQueueMenuItem(inventory, 34, Material.END_CRYSTAL, "Vanilla", "vanilla");
        inventory.setItem(39, coloredMenuItem(Material.BARRIER, "Close", ChatColor.RED));
        inventory.setItem(41, coloredMenuItem(Material.ENCHANTED_BOOK, "Kit Edit", ChatColor.GREEN));
        player.openInventory(inventory);
    }

    private void addQueueMenuItem(Inventory inventory, int slot, Material material, String label, String kit) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&f" + label));
        meta.setLore(List.of(color("&fPlayers waiting: &f" + queueSize(kit))));
        item.setItemMeta(meta);
        inventory.setItem(slot, item);
    }

    private ItemStack menuPane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setHideTooltip(true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack coloredMenuItem(Material material, String label, ChatColor chatColor) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(chatColor + label);
        item.setItemMeta(meta);
        return item;
    }

    private void joinQueue(Player player, String kit) {
        if (!defaultKits.containsKey(kit)) return;
        if (isBusy(player.getUniqueId())) { tell(player, "&cYou cannot join the queue while busy."); return; }

        UUID playerId = player.getUniqueId();
        LinkedHashSet<UUID> selectedQueue = duelQueues.get(kit);
        if (selectedQueue != null && selectedQueue.remove(playerId)) {
            if (selectedQueue.isEmpty()) duelQueues.remove(kit);
            tell(player, "&eYou left the &f" + titleCase(kit) + " &eDuel Queue.");
            return;
        }

        removeFromQueue(playerId);
        duelQueues.computeIfAbsent(kit, ignored -> new LinkedHashSet<>()).add(playerId);
        tell(player, "&aJoined the &f" + titleCase(kit) + " &aDuel Queue. &fClick it again to leave.");
        matchQueue(kit);
    }

    private void matchQueue(String kit) {
        LinkedHashSet<UUID> queue = duelQueues.get(kit);
        if (queue == null) return;
        while (queue.size() >= 2) {
            List<UUID> ids = new ArrayList<>(queue);
            UUID firstId = ids.get(0), secondId = ids.get(1);
            Player first = Bukkit.getPlayer(firstId), second = Bukkit.getPlayer(secondId);
            if (first == null || !first.isOnline() || isBusy(firstId)) { queue.remove(firstId); continue; }
            if (second == null || !second.isOnline() || isBusy(secondId)) { queue.remove(secondId); continue; }
            if (findFreeArena("duel", kit) == null) {
                tell(first, "&cNo free arena is configured for kit &f" + kit + "&c.");
                tell(second, "&cNo free arena is configured for kit &f" + kit + "&c.");
                return;
            }
            queue.remove(firstId);
            queue.remove(secondId);
            if (startMatch(first, second, kit, defaultFirstTo(kit))) {
                showMatchFound(first);
                showMatchFound(second);
            }
        }
        if (queue.isEmpty()) duelQueues.remove(kit);
    }

    private void showMatchFound(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_WOODEN_BUTTON_CLICK_ON, 1.0f, 1.0f);
        player.addPotionEffect(new PotionEffect(
                org.bukkit.potion.PotionEffectType.DARKNESS,
                40,
                0,
                false,
                false,
                false
        ));
        player.showTitle(Title.title(
                MINI_MESSAGE.deserialize("<gold><bold>⚔ Match Found ⚔"),
                Component.empty(),
                Title.Times.times(
                        Duration.ofMillis(250),
                        Duration.ofSeconds(2),
                        Duration.ofMillis(500)
                )
        ));
    }

    private boolean removeFromQueue(UUID playerId) {
        boolean removed = false;
        Iterator<Map.Entry<String, LinkedHashSet<UUID>>> iterator = duelQueues.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, LinkedHashSet<UUID>> entry = iterator.next();
            removed |= entry.getValue().remove(playerId);
            if (entry.getValue().isEmpty()) iterator.remove();
        }
        return removed;
    }

    private int queueSize(String kit) { Set<UUID> queue = duelQueues.get(kit); return queue == null ? 0 : queue.size(); }
    private String titleCase(String value) { return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1).replace('_', ' '); }
    private String color(String value) { return ChatColor.translateAlternateColorCodes('&', value == null ? "" : value); }

    private void giveLobbyItems(Player player) {
        PlayerInventory inventory = player.getInventory();
        inventory.setItem(0, createQueueItem());
        inventory.setItem(1, namedItem(Material.GOLDEN_SWORD, "&r&cDuel"));
        inventory.setItem(2, null); inventory.setItem(3, null);
        inventory.setItem(4, namedItem(Material.CAKE, "&r&dParty"));
        inventory.setItem(5, null); inventory.setItem(6, null);
        inventory.setItem(7, createKitEditorItem());
        inventory.setItem(8, namedItem(Material.COMPASS, "&r&eSettings"));
    }

    private ItemStack createQueueItem() {
        ItemStack item = namedItem(Material.DIAMOND_SWORD, "&r&bDuel Queue");
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "duel_queue"), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createKitEditorItem() {
        ItemStack item = namedItem(Material.KNOWLEDGE_BOOK, "&r&aKit Editor");
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "kit_editor"), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isKitEditorItem(ItemStack item) {
        if (item == null || item.getType() != Material.KNOWLEDGE_BOOK || !item.hasItemMeta()) return false;
        Byte marker = item.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "kit_editor"), PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }

    private ItemStack namedItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta(); meta.setDisplayName(color(name)); item.setItemMeta(meta);
        return item;
    }

    private void updateDuelActionBars() {
        for (Map.Entry<UUID, Match> entry : matches.entrySet()) {
            Match match = entry.getValue();
            if (!match.first.equals(entry.getKey())) continue;
            Player first = Bukkit.getPlayer(match.first);
            Player second = Bukkit.getPlayer(match.second);
            if (first == null || second == null || !first.isOnline() || !second.isOnline()) continue;

            first.sendActionBar(MINI_MESSAGE.deserialize(
                    "<head:" + first.getName() + ":true> <#3498FF>" + match.firstScore
                            + "</#3498FF> <white>-</white> <#FF4040>" + match.secondScore
                            + "</#FF4040> <head:" + second.getName() + ":true>"));
            second.sendActionBar(MINI_MESSAGE.deserialize(
                    "<head:" + second.getName() + ":true> <#FF4040>" + match.secondScore
                            + "</#FF4040> <white>-</white> <#3498FF>" + match.firstScore
                            + "</#3498FF> <head:" + first.getName() + ":true>"));
        }
    }

    private void updateSidebars() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Match match = matches.get(player.getUniqueId());
            if (match == null) updateSidebar(player, null);
            else updateSidebar(player, match);
        }
    }

    private void updateSidebar(Player player, Match match) {
        // Apply the player-list UI on every player's active scoreboard.
        player.sendPlayerListHeaderAndFooter(
                MINI_MESSAGE.deserialize("\n<gradient:#007DFC:#00E8FC><bold>Japan PVP</bold></gradient>\n<white>Online "
                        + Bukkit.getOnlinePlayers().size() + " / " + Bukkit.getMaxPlayers() + "</white>\n"),
                MINI_MESSAGE.deserialize("\n<#00ADFC>/ᴅɪsᴄᴏʀᴅ</#00ADFC>\n<yellow>⌚ Time</yellow><white>: </white><yellow>"
                        + LocalTime.now(TOKYO_ZONE).format(TOKYO_TIME_FORMAT)
                        + "</yellow> <green>📶 Ping</green><white>: </white><green>" + player.getPing() + " ms</green>\n"));
        if (!scoreboardConfig.getBoolean("scoreboard.enabled", true)) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (manager != null) {
                Scoreboard mainScoreboard = manager.getMainScoreboard();
                updateTabOrdering(mainScoreboard);
                player.setScoreboard(mainScoreboard);
            }
            sidebars.remove(player.getUniqueId());
            return;
        }
        Scoreboard scoreboard = sidebars.get(player.getUniqueId());
        if (scoreboard == null) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (manager == null) return;
            scoreboard = manager.getNewScoreboard();
            Objective objective = scoreboard.registerNewObjective("jppvp", "dummy",
                    MINI_MESSAGE.deserialize(
                            scoreboardConfig.getString("scoreboard.title", "<gradient:#007DFC:#00E8FC><bold>DonutSMP</bold></gradient>")));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            objective.numberFormat(NumberFormat.blank());
            sidebars.put(player.getUniqueId(), scoreboard);
            player.setScoreboard(scoreboard);
        }
        updateTabOrdering(scoreboard);
        Objective objective = scoreboard.getObjective("jppvp");
        if (objective == null) return;
        objective.displayName(MINI_MESSAGE.deserialize(match == null
                ? scoreboardConfig.getString("scoreboard.title", "<gradient:#007DFC:#00E8FC><bold>DonutSMP</bold></gradient>")
                : scoreboardConfig.getString("duel.scoreboard.title", "<gold><bold>Duel</bold></gold>")));
        for (String entry : new HashSet<>(scoreboard.getEntries())) scoreboard.resetScores(entry);

        List<String> lines = new ArrayList<>();
        if (match == null) {
            String path = "players." + player.getUniqueId();
            int kills = playerStats.getInt(path + ".kills", 0);
            int deaths = playerStats.getInt(path + ".deaths", 0);
            double kdr = deaths == 0 ? kills : (double) kills / deaths;
            String tokyoTime = java.time.LocalDateTime.now(TOKYO_ZONE).format(TOKYO_DATE_FORMAT);

            Map<String, String> lobbyPlaceholders = new HashMap<>();
            lobbyPlaceholders.put("player", player.getName());
            lobbyPlaceholders.put("kills", String.valueOf(kills));
            lobbyPlaceholders.put("deaths", String.valueOf(deaths));
            lobbyPlaceholders.put("kdr", String.format(Locale.US, "%.2f", kdr));
            lobbyPlaceholders.put("playtime", formatPlaytime(
                    player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L));
            lobbyPlaceholders.put("ping", String.valueOf(player.getPing()));
            lobbyPlaceholders.put("time", tokyoTime);

            lines.addAll(scoreboardConfig.getStringList("scoreboard.lines"));
            if (lines.isEmpty()) {
                lines.add("&eHey, {player}!");
                lines.add("&fUse &b🗡 &fto queue.");
                lines.add("&for &b/duel &fto duel.");
                lines.add("&cKills: &f{kills}");
                lines.add("&6Deaths: &f{deaths}");
                lines.add("&bKDR: &f{kdr}");
                lines.add("&ePlaytime: &f{playtime}");
                lines.add("&aPing: &f{ping}ms");
                lines.add("&eTime: &f{time}");
            }
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                for (Map.Entry<String, String> placeholder : lobbyPlaceholders.entrySet()) {
                    line = line.replace("{" + placeholder.getKey() + "}", placeholder.getValue());
                }
                lines.set(i, line);
            }
        } else {
            if (scoreboardConfig.getBoolean("duel.scoreboard.enabled", true)) {
                lines.addAll(scoreboardConfig.getStringList("duel.scoreboard.lines"));
            }
            if (lines.isEmpty()) {
                lines.add("");
                lines.add("<head:{you-head}:true> <{you-color}>{your_score}</{you-color}> <white>-</white> <{opponent-color}>{opponent_score}</{opponent-color}> <head:{opponent-head}:true>");
                lines.add("");
                lines.add("<{you-color}>You");
                lines.add("<white>{you}");
                lines.add("");
                lines.add("<{opponent-color}>Opponent");
                lines.add("<white>{opponent}");
                lines.add("");
                lines.add("<yellow>Kit: {kit}");
                lines.add("<yellow>Round: {round}");
                lines.add("<yellow>FT: {ft}");
                lines.add("");
                lines.add("<white>⌚ {time}");
            }
        }

        Map<String, String> placeholders = new HashMap<>();
        if (match != null) {
            UUID opponentId = match.opponent(player.getUniqueId());
            Player opponent = Bukkit.getPlayer(opponentId);
            boolean first = match.first.equals(player.getUniqueId());
            placeholders.put("you-head", player.getName());
            placeholders.put("opponent-head", opponent == null ? "Unknown" : opponent.getName());
            placeholders.put("you", player.getName());
            placeholders.put("opponent", opponent == null ? "Unknown" : opponent.getName());
            placeholders.put("your_score", String.valueOf(first ? match.firstScore : match.secondScore));
            placeholders.put("opponent_score", String.valueOf(first ? match.secondScore : match.firstScore));
            placeholders.put("you-color", first ? "#3498FF" : "#FF4040");
            placeholders.put("opponent-color", first ? "#FF4040" : "#3498FF");
            placeholders.put("kit", titleCase(match.kit));
            placeholders.put("round", String.valueOf(match.firstScore + match.secondScore + 1));
            placeholders.put("ft", String.valueOf(match.firstTo));
            placeholders.put("time", java.time.LocalDateTime.now(TOKYO_ZONE).format(TOKYO_DATE_FORMAT));
        }

        int score = lines.size();
        int index = 0;
        for (String line : lines) {
            String rendered = line;
            for (Map.Entry<String, String> placeholder : placeholders.entrySet()) {
                rendered = rendered.replace("{" + placeholder.getKey() + "}", placeholder.getValue());
            }
            String entry = ChatColor.values()[index++].toString();
            objective.getScore(entry).setScore(score--);
            objective.getScore(entry).customName(match != null
                    ? MINI_MESSAGE.deserialize(rendered)
                    : MINI_MESSAGE.deserialize(rendered));
        }
        updateTabOrdering(scoreboard);
        if (player.getScoreboard() != scoreboard) player.setScoreboard(scoreboard);
    }

    /**
     * Sorts the player list by JPPVP permission rank. Scoreboard team names
     * define the order in the vanilla player list, so the numeric prefixes
     * keep the highest rank at the top without changing displayed names.
     */
    private void updateTabOrdering(Scoreboard scoreboard) {
        String[] rankIds = {"owner", "admin", "mod", "helper", "media", "plus", "default"};
        // Scoreboard team identifiers are limited to 16 characters.
        String[] teamNames = {
                "jpt00_owner",
                "jpt01_admin",
                "jpt02_mod",
                "jpt03_helper",
                "jpt04_media",
                "jpt05_plus",
                "jpt06_default"
        };
        Team[] teams = new Team[teamNames.length];
        for (int i = 0; i < teamNames.length; i++) {
            Team team = scoreboard.getTeam(teamNames[i]);
            if (team == null) team = scoreboard.registerNewTeam(teamNames[i]);
            team.prefix(rankPrefix(rankIds[i]));
            team.suffix(Component.empty());
            team.setColor(ChatColor.WHITE);
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.ALWAYS);
            team.setOption(Team.Option.DEATH_MESSAGE_VISIBILITY, Team.OptionStatus.ALWAYS);
            teams[i] = team;
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            int rank = rankIds.length - 1;
            for (int i = 0; i < rankIds.length; i++) {
                if (online.hasPermission("jppvp." + rankIds[i])) {
                    rank = i;
                    break;
                }
            }
            Team current = scoreboard.getEntryTeam(online.getName());
            Team desired = teams[rank];
            if (current != desired) {
                if (current != null) current.removeEntry(online.getName());
                desired.addEntry(online.getName());
            }

            // Set the player-list name and ordering explicitly instead of relying
            // only on scoreboard-team rendering in the TAB list.
            String color = rankColor(rankIds[rank]);
            Component listName = color == null
                    ? Component.text(online.getName(), NamedTextColor.WHITE)
                    : Component.text(online.getName(), TextColor.fromHexString(color));
            online.playerListName(listName);
            online.setPlayerListOrder(rank);
        }

        for (Team team : teams) {
            for (String entry : new HashSet<>(team.getEntries())) {
                if (Bukkit.getPlayerExact(entry) == null) team.removeEntry(entry);
            }
        }
    }

    private String rankColor(String rank) {
        return switch (rank) {
            case "owner" -> "#00A6FF";
            case "admin" -> "#F74302";
            case "mod" -> "#00FC88";
            case "helper" -> "#00FCE7";
            case "media" -> "#FF00A9";
            case "plus" -> "#1698FF";
            default -> null;
        };
    }

    private Component rankPrefix(String rank) {
        String color = rankColor(rank);
        if (color == null) return Component.empty();
        String label = switch (rank) {
            case "owner" -> "OWNER";
            case "admin" -> "ADMIN";
            case "mod" -> "MOD";
            case "helper" -> "HELPER";
            case "media" -> "📹️";
            case "plus" -> "+";
            default -> "";
        };
        return MINI_MESSAGE.deserialize("<bold><" + color + ">" + label + " </" + color + "></bold>");
    }

    private Component rankDisplayName(Player player) {
        String rank = getRank(player);
        String color = rankColor(rank);
        Component name = color == null
                ? Component.text(player.getName(), NamedTextColor.WHITE)
                : Component.text(player.getName(), TextColor.fromHexString(color));
        return rankPrefix(rank).append(name);
    }

    private Component normalizeChatMessage(Component component) {
        List<Component> normalizedChildren = component.children().stream()
                .map(this::normalizeChatMessage)
                .toList();
        return component
                .color(NamedTextColor.WHITE)
                .decoration(TextDecoration.BOLD, TextDecoration.State.FALSE)
                .children(normalizedChildren);
    }

    @EventHandler
    public void onRankChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String rank = getRank(player);
        Match match = matches.get(player.getUniqueId());
        String nameColor = match == null ? rankColor(rank)
                : (match.first.equals(player.getUniqueId()) ? "#3498FF" : "#FF4040");
        Component prefix = rankPrefix(rank);
        Component name = nameColor == null
                ? Component.text(player.getName(), NamedTextColor.WHITE)
                : Component.text(player.getName(), TextColor.fromHexString(nameColor));
        Component message = normalizeChatMessage(event.message());
        event.renderer((source, sourceDisplayName, renderedMessage, viewer) ->
                prefix.append(name).append(Component.text(": ")).append(message));
    }

    private String getRank(Player player) {
        String[] ranks = {"owner", "admin", "mod", "helper", "media", "plus"};
        for (String rank : ranks) {
            if (player.hasPermission("jppvp." + rank)) return rank;
        }
        return "default";
    }

    private String formatPlaytime(long totalSeconds) {
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        return hours + "h " + minutes + "m";
    }

    private String formatElapsedTime(long elapsedMillis) {
        long totalSeconds = Math.max(0L, elapsedMillis / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private void recordMatchResult(Match match, UUID winnerId) {
        if (winnerId == null) return;
        UUID loserId = match.opponent(winnerId);
        String winnerPath = "players." + winnerId;
        String loserPath = "players." + loserId;
        playerStats.set(winnerPath + ".wins", playerStats.getInt(winnerPath + ".wins", 0) + 1);
        playerStats.set(winnerPath + ".winstreak", playerStats.getInt(winnerPath + ".winstreak", 0) + 1);
        playerStats.set(loserPath + ".losses", playerStats.getInt(loserPath + ".losses", 0) + 1);
        playerStats.set(loserPath + ".winstreak", 0);
        Player winner = Bukkit.getPlayer(winnerId);
        Player loser = Bukkit.getPlayer(loserId);
        if (winner != null) playerStats.set(winnerPath + ".name", winner.getName());
        if (loser != null) playerStats.set(loserPath + ".name", loser.getName());
        save(playerStats, playerStatsFile);
    }

    private void clearDuelActionBar(Player player) {
        player.sendActionBar(net.kyori.adventure.text.Component.empty());
    }

    private void prepareForRound(Player player, Location spawn) {
        player.closeInventory();
        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(Math.max(1.0, player.getAttribute(Attribute.MAX_HEALTH).getValue()));
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setFireTicks(0);
        player.setFallDistance(0f);
        player.setLevel(0);
        player.setExp(0f);
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        player.setAllowFlight(false);
        player.setFlying(false);
        player.teleport(spawn);
    }

    private void giveKit(Player player, String kit) {
        ItemStack[] layout = getPlayerLayout(player.getUniqueId(), kit);
        PlayerInventory inv = player.getInventory();
        inv.clear();
        for (int i=0;i<Math.min(36, layout.length);i++) inv.setItem(i, cloneItem(layout[i]));
        if (layout.length >= 40) {
            inv.setArmorContents(new ItemStack[]{cloneItem(layout[36]),cloneItem(layout[37]),cloneItem(layout[38]),cloneItem(layout[39])});
        }
        if (layout.length >= 41) inv.setItemInOffHand(cloneItem(layout[40]));
        player.updateInventory();
    }

    private void saveSnapshot(Player player) {
        String path = "players." + player.getUniqueId();
        PlayerInventory inv = player.getInventory();
        playerState.set(path + ".name", player.getName());
        playerState.set(path + ".contents", Arrays.asList(inv.getStorageContents()));
        playerState.set(path + ".armor", Arrays.asList(inv.getArmorContents()));
        playerState.set(path + ".offhand", inv.getItemInOffHand());
        playerState.set(path + ".gamemode", player.getGameMode().name());
        playerState.set(path + ".health", player.getHealth());
        playerState.set(path + ".food", player.getFoodLevel());
        playerState.set(path + ".saturation", player.getSaturation());
        playerState.set(path + ".level", player.getLevel());
        playerState.set(path + ".exp", player.getExp());
        playerState.set(path + ".fire-ticks", player.getFireTicks());
        playerState.set(path + ".allow-flight", player.getAllowFlight());
        playerState.set(path + ".flying", player.isFlying());
        playerState.set(path + ".effects", new ArrayList<>(player.getActivePotionEffects()));
        playerState.set(path + ".location.world", player.getWorld().getName());
        playerState.set(path + ".location.x", player.getLocation().getX());
        playerState.set(path + ".location.y", player.getLocation().getY());
        playerState.set(path + ".location.z", player.getLocation().getZ());
        playerState.set(path + ".location.yaw", player.getLocation().getYaw());
        playerState.set(path + ".location.pitch", player.getLocation().getPitch());
        save(playerState, playerStateFile);
    }

    private void restoreSnapshot(Player player) {
        String path = "players." + player.getUniqueId();
        if (!playerState.contains(path)) return;
        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setStorageContents(toItems(playerState.getList(path + ".contents"), 36));
        inv.setArmorContents(toItems(playerState.getList(path + ".armor"), 4));
        inv.setItemInOffHand(playerState.getItemStack(path + ".offhand"));
        try { player.setGameMode(GameMode.valueOf(playerState.getString(path + ".gamemode", "SURVIVAL"))); }
        catch (IllegalArgumentException ignored) { player.setGameMode(GameMode.SURVIVAL); }
        player.setFoodLevel(playerState.getInt(path + ".food", 20));
        player.setSaturation((float) playerState.getDouble(path + ".saturation", 20));
        player.setLevel(playerState.getInt(path + ".level", 0));
        player.setExp((float) playerState.getDouble(path + ".exp", 0));
        player.setFireTicks(playerState.getInt(path + ".fire-ticks", 0));
        player.setAllowFlight(playerState.getBoolean(path + ".allow-flight", false));
        if (player.getAllowFlight()) player.setFlying(playerState.getBoolean(path + ".flying", false));
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        for (Object savedEffect : playerState.getList(path + ".effects", Collections.emptyList())) {
            if (savedEffect instanceof PotionEffect effect) player.addPotionEffect(effect);
        }
        double max = player.getAttribute(Attribute.MAX_HEALTH).getValue();
        player.setHealth(Math.max(1.0, Math.min(max, playerState.getDouble(path + ".health", max))));
        String worldName = playerState.getString(path + ".location.world");
        World world = worldName == null ? null : Bukkit.getWorld(worldName);
        if (world != null) {
            Location loc = new Location(world, playerState.getDouble(path + ".location.x"),
                    playerState.getDouble(path + ".location.y"), playerState.getDouble(path + ".location.z"),
                    (float) playerState.getDouble(path + ".location.yaw"), (float) playerState.getDouble(path + ".location.pitch"));
            player.teleport(loc);
        }
        playerState.set(path, null);
        save(playerState, playerStateFile);
        player.updateInventory();
    }

    private ItemStack[] toItems(List<?> list, int size) {
        ItemStack[] result = new ItemStack[size];
        if (list == null) return result;
        for (int i=0;i<Math.min(size,list.size());i++) if (list.get(i) instanceof ItemStack item) result[i]=item.clone();
        return result;
    }

    private void handleDeath(Player loser) {
        Match match = matches.get(loser.getUniqueId());
        if (match == null || match.finished || match.roundResolving) return;
        match.roundResolving = true;
        UUID winnerId = match.opponent(loser.getUniqueId());
        Player winner = Bukkit.getPlayer(winnerId);
        if (loser.getUniqueId().equals(match.first)) match.secondScore++; else match.firstScore++;
        int winnerScore = loser.getUniqueId().equals(match.first) ? match.secondScore : match.firstScore;
        if (winner != null && winner.isOnline()) {
            showDuelTitle(winner, "<gold>Round won", scoreTextFor(winner, match), 35);
        }
        if (loser.isOnline()) showDuelTitle(loser, "<red>Round lost", Component.empty(), 35);
        if (winnerScore >= match.firstTo) {
            finishMatch(match, winnerId, "won");
        } else {
            Player first = Bukkit.getPlayer(match.first), second = Bukkit.getPlayer(match.second);
            if (first != null && second != null) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (match.finished || matches.get(first.getUniqueId()) != match
                            || matches.get(second.getUniqueId()) != match
                            || !first.isOnline() || !second.isOnline()) return;
                    match.roundResolving = false;
                    prepareForRound(first, match.firstSpawn);
                    prepareForRound(second, match.secondSpawn);
                    giveKit(first, match.kit);
                    giveKit(second, match.kit);
                    startRoundCountdown(match);
                }, 2L);
            }
        }
    }

    private Component scoreTextFor(Player viewer, Match match) {
        boolean bluePerspective = match.first.equals(viewer.getUniqueId());
        int ownScore = bluePerspective ? match.firstScore : match.secondScore;
        int opponentScore = bluePerspective ? match.secondScore : match.firstScore;
        String ownColor = bluePerspective ? "#3498FF" : "#FF4040";
        String opponentColor = bluePerspective ? "#FF4040" : "#3498FF";
        return MINI_MESSAGE.deserialize("<red><bold>Score ")
                .append(Component.text(ownScore, TextColor.fromHexString(ownColor)))
                .append(Component.text(" - ", NamedTextColor.WHITE))
                .append(Component.text(opponentScore, TextColor.fromHexString(opponentColor)));
    }

    private void showDuelTitle(Player player, String title, Component subtitle, long stayMillis) {
        player.showTitle(Title.title(
                MINI_MESSAGE.deserialize(title),
                subtitle,
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(stayMillis), Duration.ofMillis(250))));
    }

    private void startRoundCountdown(Match match) {
        int countdownId = ++match.countdownId;
        final int[] remaining = {5};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (matches.get(match.first) != match || matches.get(match.second) != match
                    || match.countdownId != countdownId) {
                task[0].cancel();
                return;
            }
            Player first = Bukkit.getPlayer(match.first);
            Player second = Bukkit.getPlayer(match.second);
            if (first == null || second == null || !first.isOnline() || !second.isOnline()) {
                task[0].cancel();
                return;
            }
            if (remaining[0] > 0) {
                Component countdown = MINI_MESSAGE.deserialize("<gold>" + remaining[0]);
                first.sendActionBar(countdown);
                second.sendActionBar(countdown);
                remaining[0]--;
                return;
            }
            first.sendActionBar(Component.empty());
            second.sendActionBar(Component.empty());
            showDuelTitle(first, "<gold>⚔ FIGHT ⚔", Component.empty(), 30);
            showDuelTitle(second, "<gold>⚔ FIGHT ⚔", Component.empty(), 30);
            task[0].cancel();
        }, 0L, 20L);
    }

    private void finishMatch(Match match, UUID winnerId, String result) {
        if (match == null || match.finished) return;
        match.finished = true;
        match.roundResolving = true;
        match.countdownId++;
        org.bukkit.scheduler.BukkitTask firstDisconnect = disconnectTasks.remove(match.first);
        org.bukkit.scheduler.BukkitTask secondDisconnect = disconnectTasks.remove(match.second);
        if (firstDisconnect != null) firstDisconnect.cancel();
        if (secondDisconnect != null) secondDisconnect.cancel();
        matches.remove(match.first, match);
        matches.remove(match.second, match);
        Player first = Bukkit.getPlayer(match.first), second = Bukkit.getPlayer(match.second);
        try {
            recordMatchResult(match, winnerId);
        } catch (RuntimeException exception) {
            plugin.getLogger().severe("Could not record Duel result for " + match.first + " vs "
                    + match.second + ": " + exception.getMessage());
        }
        try {
            if (match.snapshotFile != null && !match.snapshotFile.isBlank()) {
                restoreArenaSnapshot(match.snapshotFile);
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().severe("Could not restore Arena snapshot '" + match.snapshotFile
                    + "': " + exception.getMessage());
        } finally {
            busyArenas.remove(arenaKey(match.format, match.kit, match.arena));
        }
        if (first != null && first.isOnline()) clearDuelActionBar(first);
        if (second != null && second.isOnline()) clearDuelActionBar(second);
        if (first != null && first.isOnline() && !first.isDead()) restoreSnapshot(first);
        if (second != null && second.isOnline() && !second.isDead()) restoreSnapshot(second);
        if (first != null && first.isOnline()) {
            boolean won = winnerId != null && winnerId.equals(first.getUniqueId());
            showDuelTitle(first, won ? "<gold><bold>🏆️ VICTORY 🏆️" : "<red><bold>☠ DEFEAT ☠",
                    scoreTextFor(first, match), 60);
        }
        if (second != null && second.isOnline()) {
            boolean won = winnerId != null && winnerId.equals(second.getUniqueId());
            showDuelTitle(second, won ? "<gold><bold>🏆️ VICTORY 🏆️" : "<red><bold>☠ DEFEAT ☠",
                    scoreTextFor(second, match), 60);
        }
    }

    private boolean leave(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) return tell(sender, "&cPlayers only.");
        Match match = matches.get(player.getUniqueId());
        if (match != null) {
            finishMatch(match, match.opponent(player.getUniqueId()), "forfeit");
            return true;
        }
        PendingDuel request = pending.remove(player.getUniqueId());
        if (request != null) return tell(player, "&aPending duel request cancelled.");
        for (Map.Entry<UUID, PendingDuel> entry : new ArrayList<>(pending.entrySet())) {
            if (entry.getValue().sender().equals(player.getUniqueId())) {
                pending.remove(entry.getKey());
                Player target = Bukkit.getPlayer(entry.getKey());
                if (target != null) tell(target, "&eThe duel request was cancelled.");
            }
        }
        tell(player, "&fYou are not in a duel.");
        return true;
    }

    private boolean arena(CommandSender sender, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("help")) {
            tell(sender, "&bArena setup guide:");
            tell(sender, "&e1. &fStand at the first spawn and run &b/arena <kit> <name> spawn1");
            tell(sender, "&e2. &fStand at the second spawn and run &b/arena <kit> <name> spawn2");
            tell(sender, "&e3. &fSet the region corners with &b/arena <kit> <name> pos1 &fand &bpos2");
            tell(sender, "&e4. &fSave the arena region with &b/arena <kit> <name> save");
            tell(sender, "&e5. &fRemove an arena with &b/arena remove <kit> <name>");
            tell(sender, "&fUse /arena list to see saved arena names.");
            return true;
        }
        if (!(sender instanceof Player player)) return tell(sender, "&cPlayers only.");
        if (!player.hasPermission("jppvp.admin")) return tell(player, "&cYou do not have permission.");

        // Compact arena syntax: /arena <kit> <name> <pos1|pos2|spawn1|spawn2|save>
        if (args.length == 3 && !Set.of("help", "list", "set", "save", "remove", "pos1", "pos2")
                .contains(args[0].toLowerCase(Locale.ROOT))) {
            String kit = normalizeKit(args[0]);
            String arenaName = args[1];
            String action = args[2].toLowerCase(Locale.ROOT);
            if (!defaultKits.containsKey(kit)) return tell(player, "&cUnknown kit.");
            if (!arenaName.matches("[A-Za-z0-9_-]{1,48}")) return tell(player, "&cArena names may contain only letters, numbers, _ and -.");
            String base = "arenas.duel." + kit + "." + arenaName;
            Location location = player.getLocation();
            switch (action) {
                case "pos1", "pos2" -> {
                    Map<UUID, Location> positions = action.equals("pos1") ? arenaPos1 : arenaPos2;
                    positions.put(player.getUniqueId(), location.getBlock().getLocation());
                    return tell(player, "&aArena " + action + " set.");
                }
                case "spawn1", "spawn2" -> {
                    String path = base + "." + action;
                    arenas.set(path + ".world", location.getWorld().getName());
                    arenas.set(path + ".x", location.getX());
                    arenas.set(path + ".y", location.getY());
                    arenas.set(path + ".z", location.getZ());
                    arenas.set(path + ".yaw", location.getYaw());
                    arenas.set(path + ".pitch", location.getPitch());
                    if (!save(arenas, arenasFile)) return tell(player, "&cCould not save arena spawn.");
                    return tell(player, "&aArena " + action + " saved for &f" + kit + "/" + arenaName + "&a.");
                }
                case "save" -> {
                    return arena(player, new String[]{"save", "duel", kit, arenaName});
                }
                default -> {
                    return tell(player, "&cUsage: /arena <kit> <name> <pos1|pos2|spawn1|spawn2|save>");
                }
            }
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("remove")) {
            String kit = normalizeKit(args[1]);
            String arenaName = args[2];
            if (!defaultKits.containsKey(kit)) return tell(player, "&cUnknown kit.");
            if (!arenaName.matches("[A-Za-z0-9_-]{1,48}")) return tell(player, "&cInvalid arena name.");
            if (busyArenas.contains(arenaKey("duel", kit, arenaName))) {
                return tell(player, "&cThat arena is currently being used by a Duel.");
            }
            String base = "arenas.duel." + kit + "." + arenaName;
            if (!arenas.isConfigurationSection(base)) return tell(player, "&cThat arena does not exist.");
            String snapshotPath = "arena-snapshots/duel/" + kit + "/" + arenaName + ".yml";
            File snapshot = new File(plugin.getDataFolder(), snapshotPath);
            if (snapshot.exists() && !snapshot.delete()) {
                return tell(player, "&cCould not delete the arena snapshot; arena was not removed.");
            }
            arenas.set(base, null);
            if (!save(arenas, arenasFile)) return tell(player, "&cCould not save arena removal.");
            busyArenas.remove(arenaKey("duel", kit, arenaName));
            return tell(player, "&aRemoved arena &f" + kit + "/" + arenaName + "&a.");
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            Set<String> names = new TreeSet<>();
            if (arenas.isConfigurationSection("arenas")) {
                for (String format : arenas.getConfigurationSection("arenas").getKeys(false)) {
                    var section = arenas.getConfigurationSection("arenas." + format);
                    if (section != null) for (String kit : section.getKeys(false)) {
                        var kitsSection = arenas.getConfigurationSection("arenas." + format + "." + kit);
                        if (kitsSection != null) names.addAll(kitsSection.getKeys(false));
                    }
                }
            }
            tell(player, "&bArenas: &f" + (names.isEmpty() ? "None" : String.join(", ", names)));
            return true;
        }
        if (args.length == 1 && (args[0].equalsIgnoreCase("pos1") || args[0].equalsIgnoreCase("pos2"))) {
            Map<UUID, Location> positions = args[0].equalsIgnoreCase("pos1") ? arenaPos1 : arenaPos2;
            positions.put(player.getUniqueId(), player.getLocation().getBlock().getLocation());
            tell(player, "&aArena " + args[0] + " set to &f" + player.getLocation().getBlockX() + ", " + player.getLocation().getBlockY() + ", " + player.getLocation().getBlockZ());
            return true;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("save")) {
            String format = normalizeFormat(args[1]), kit = normalizeKit(args[2]), arenaName = args[3];
            String base = "arenas." + format + "." + kit + "." + arenaName;
            if (!arenas.contains(base + ".spawn1") || !arenas.contains(base + ".spawn2")) {
                return tell(player, "&cSet both arena spawns first with /arena set.");
            }
            Location one = arenaPos1.get(player.getUniqueId()), two = arenaPos2.get(player.getUniqueId());
            if (one == null || two == null || !one.getWorld().equals(two.getWorld())) return tell(player, "&cSet pos1 and pos2 in the same world first.");
            int minX=Math.min(one.getBlockX(),two.getBlockX()), maxX=Math.max(one.getBlockX(),two.getBlockX());
            int minY=Math.min(one.getBlockY(),two.getBlockY()), maxY=Math.max(one.getBlockY(),two.getBlockY());
            int minZ=Math.min(one.getBlockZ(),two.getBlockZ()), maxZ=Math.max(one.getBlockZ(),two.getBlockZ());
            long volume=(long)(maxX-minX+1)*(maxY-minY+1)*(maxZ-minZ+1);
            if (volume > 100000) return tell(player, "&cArena region is too large (maximum 100,000 blocks).");
            String relative = "arena-snapshots/" + format + "/" + kit + "/" + arenaName + ".yml";
            File file = new File(plugin.getDataFolder(), relative);
            YamlConfiguration snapshot = new YamlConfiguration();
            snapshot.set("world", one.getWorld().getName());
            snapshot.set("min.x", minX); snapshot.set("min.y", minY); snapshot.set("min.z", minZ);
            int index=0;
            for (int x=minX;x<=maxX;x++) for (int y=minY;y<=maxY;y++) for (int z=minZ;z<=maxZ;z++) {
                Block block=one.getWorld().getBlockAt(x,y,z);
                String path="blocks."+index++;
                snapshot.set(path+".x", x-minX); snapshot.set(path+".y", y-minY); snapshot.set(path+".z", z-minZ);
                snapshot.set(path+".data", block.getBlockData().getAsString());
                BlockState state=block.getState();
                if (state instanceof Container container) snapshot.set(path+".inventory", Arrays.asList(container.getInventory().getContents()));
            }
            try {
                File parent=file.getParentFile(); if (!parent.exists()) parent.mkdirs();
                snapshot.save(file);
            } catch (IOException ex) {
                plugin.getLogger().severe("Could not save arena snapshot: " + ex.getMessage());
                return tell(player, "&cCould not save arena snapshot.");
            }
            arenas.set(base + ".snapshot", relative);
            save(arenas, arenasFile);
            tell(player, "&aSaved arena region (&f" + volume + " &ablocks). It will be restored after each duel.");
            return true;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("set") || (args.length != 4 && args.length != 5)) {
            tell(player, "&cUsage: /arena help | set <format> <kit> <name> <1|2> | pos1 | pos2 | save <format> <kit> <name>");
            return true;
        }
        String format = normalizeFormat(args[1]);
        String kit = args.length == 5 ? normalizeKit(args[2]) : "_all";
        String arena = args.length == 5 ? args[3] : args[2];
        int side;
        try { side = Integer.parseInt(args[args.length - 1]); } catch (NumberFormatException ex) { return tell(player, "&cSpawn side must be 1 or 2."); }
        if (side != 1 && side != 2) return tell(player, "&cSpawn side must be 1 or 2.");
        String path = "arenas." + format + "." + kit + "." + arena + ".spawn" + side;
        Location loc = player.getLocation();
        arenas.set(path + ".world", loc.getWorld().getName());
        arenas.set(path + ".x", loc.getX()); arenas.set(path + ".y", loc.getY()); arenas.set(path + ".z", loc.getZ());
        arenas.set(path + ".yaw", loc.getYaw()); arenas.set(path + ".pitch", loc.getPitch());
        save(arenas, arenasFile);
        tell(player, "&aArena &f" + arena + " &aspawn " + side + " saved for &f" + format + "/" + kit + "&a.");
        return true;
    }

    private void restoreArenaSnapshot(String relativePath) {
        File file = new File(plugin.getDataFolder(), relativePath);
        if (!file.isFile()) { plugin.getLogger().warning("Arena snapshot not found: " + relativePath); return; }
        YamlConfiguration snapshot = YamlConfiguration.loadConfiguration(file);
        World world = Bukkit.getWorld(snapshot.getString("world", ""));
        if (world == null) { plugin.getLogger().warning("Arena snapshot world is unavailable: " + relativePath); return; }
        int minX=snapshot.getInt("min.x"), minY=snapshot.getInt("min.y"), minZ=snapshot.getInt("min.z");
        var blocks=snapshot.getConfigurationSection("blocks");
        if (blocks == null) return;
        for (String key : blocks.getKeys(false)) {
            String path="blocks."+key;
            Block block=world.getBlockAt(minX+snapshot.getInt(path+".x"), minY+snapshot.getInt(path+".y"), minZ+snapshot.getInt(path+".z"));
            try { block.setBlockData(Bukkit.createBlockData(snapshot.getString(path+".data")), false); }
            catch (IllegalArgumentException ex) { plugin.getLogger().warning("Invalid block data in arena snapshot " + relativePath + ": " + ex.getMessage()); continue; }
            List<?> inventory=snapshot.getList(path+".inventory");
            if (inventory != null && block.getState() instanceof Container container) {
                ItemStack[] contents=new ItemStack[container.getInventory().getSize()];
                for (int i=0;i<Math.min(contents.length,inventory.size());i++) if (inventory.get(i) instanceof ItemStack item) contents[i]=item.clone();
                container.getInventory().setContents(contents);
                container.update(true, false);
            }
        }
    }

    private record ArenaChoice(String name, String key, Location spawn1, Location spawn2, String snapshotFile) {}
    private ArenaChoice findFreeArena(String format, String kit) {
        ArenaChoice specific = findFreeArenaAt("arenas." + format + "." + kit, format, kit);
        if (specific != null) return specific;
        return findFreeArenaAt("arenas." + format + "._all", format, kit);
    }
    private ArenaChoice findFreeArenaAt(String base, String format, String kit) {
        if (!arenas.isConfigurationSection(base)) return null;
        for (String name : arenas.getConfigurationSection(base).getKeys(false)) {
            String key = arenaKey(format, kit, name);
            if (busyArenas.contains(key)) continue;
            Location one = readLocation(base + "." + name + ".spawn1");
            Location two = readLocation(base + "." + name + ".spawn2");
            if (one != null && two != null) return new ArenaChoice(name,key,one,two, arenas.getString(base + "." + name + ".snapshot"));
        }
        return null;
    }
    private Location readLocation(String path) {
        String worldName = arenas.getString(path + ".world");
        World world = worldName == null ? null : Bukkit.getWorld(worldName);
        if (world == null) return null;
        return new Location(world, arenas.getDouble(path + ".x"), arenas.getDouble(path + ".y"),
                arenas.getDouble(path + ".z"), (float) arenas.getDouble(path + ".yaw"), (float) arenas.getDouble(path + ".pitch"));
    }
    private String arenaKey(String format, String kit, String arena) { return format + ":" + kit + ":" + arena; }

    private boolean kit(CommandSender sender, String[] args) {
        if (args.length >= 2 && args[0].equalsIgnoreCase("admin")
                && args[1].equalsIgnoreCase("kitroom")) {
            if (!(sender instanceof Player player)) return tell(sender, "&cPlayers only.");
            return adminKitroom.handle(player, args);
        }
        if (!(sender instanceof Player player)) return tell(sender, "&cPlayers only.");
        if (args.length == 1 && args[0].equalsIgnoreCase("admin")) {
            return tell(player, "&cUsage: /kit admin kitroom");
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            tell(player, "&bKits: &f" + String.join(", ", getKitNames()));
            return true;
        }
        if (args.length != 2) return tell(player, "&cUsage: /kit <list|edit|reset> <kit> | /kit admin kitroom");
        String action = args[0].toLowerCase(Locale.ROOT), kit = normalizeKit(args[1]);
        if (!defaultKits.containsKey(kit)) return tell(player, "&cUnknown kit.");
        if (isBusy(player.getUniqueId())) return tell(player, "&cYou cannot edit kits during a duel.");
        if (action.equals("reset")) {
            playerKits.set(player.getUniqueId() + "." + kit, null);
            save(playerKits, playerKitsFile);
            tell(player, "&aYour &f" + kit + " &akit layout has been reset.");
            return true;
        }
        if (!action.equals("edit")) return tell(player, "&cUsage: /kit <list|edit|reset> <kit>");
        openEditor(player, kit);
        return true;
    }

    private void openEditor(Player player, String kit) {
        ItemStack[] layout = getPlayerLayout(player.getUniqueId(), kit);
        if (!kit.equals("vanilla")) {
            openPagedEditor(player, kit, layout, 0);
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 54, "ᴋɪᴛ ᴇᴅɪᴛᴏʀ");
        for (int i = 0; i < 36; i++) inv.setItem(i, cloneItem(layout[i]));
        for (int i = 0; i < 4; i++) inv.setItem(36 + i, cloneItem(layout[36 + i]));
        inv.setItem(40, cloneItem(layout[40]));
        inv.setItem(45, button(Material.LIME_STAINED_GLASS_PANE, "&aSave layout", "&fSave your changes"));
        inv.setItem(49, button(Material.RED_STAINED_GLASS_PANE, "&cCancel", "&fDiscard your changes"));
        inv.setItem(53, button(Material.YELLOW_STAINED_GLASS_PANE, "&eReset", "&fRestore the default kit"));
        editors.put(player.getUniqueId(), kit);
        player.openInventory(inv);
    }

    private void openPagedEditor(Player player, String kit, ItemStack[] layout, int page) {
        UUID uuid = player.getUniqueId();
        int pageCount = (layout.length + PAGED_EDITOR_SLOTS.length - 1) / PAGED_EDITOR_SLOTS.length;
        int safePage = Math.max(0, Math.min(page, pageCount - 1));
        Inventory inv = Bukkit.createInventory(null, 9, "ᴋɪᴛ ᴇᴅɪᴛᴏʀ");
        int offset = safePage * PAGED_EDITOR_SLOTS.length;
        for (int i = 0; i < PAGED_EDITOR_SLOTS.length; i++) {
            int layoutIndex = offset + i;
            if (layoutIndex < layout.length) inv.setItem(PAGED_EDITOR_SLOTS[i], cloneItem(layout[layoutIndex]));
        }
        inv.setItem(0, button(Material.YELLOW_STAINED_GLASS_PANE, "&eReset",
                "&fLeft-click: reset kit", "&fRight-click: previous page"));
        inv.setItem(4, button(Material.RED_STAINED_GLASS_PANE, "&cCancel", "&fDiscard your changes"));
        inv.setItem(8, button(Material.GREEN_STAINED_GLASS_PANE, "&aSave",
                "&fLeft-click: save kit", "&fRight-click: next page"));
        editors.put(uuid, kit);
        pagedEditorLayouts.put(uuid, layout);
        pagedEditorPages.put(uuid, safePage);
        player.openInventory(inv);
    }

    private void capturePagedEditorPage(Player player, Inventory inventory) {
        ItemStack[] layout = pagedEditorLayouts.get(player.getUniqueId());
        Integer page = pagedEditorPages.get(player.getUniqueId());
        if (layout == null || page == null) return;
        int offset = page * PAGED_EDITOR_SLOTS.length;
        for (int i = 0; i < PAGED_EDITOR_SLOTS.length; i++) {
            int index = offset + i;
            if (index < layout.length) layout[index] = cloneItem(inventory.getItem(PAGED_EDITOR_SLOTS[i]));
        }
    }

    @EventHandler
    public void onEditorClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String kit = editors.get(player.getUniqueId());
        if (kit == null || !event.getView().getTitle().equals("ᴋɪᴛ ᴇᴅɪᴛᴏʀ")) return;

        if (kit.equals("vanilla")) {
            int raw = event.getRawSlot();
            if (raw >= 54 && event.isShiftClick()) event.setCancelled(true);
            else if (raw == 45) {
                event.setCancelled(true);
                saveEditor(player, kit, event.getView().getTopInventory());
                editors.remove(player.getUniqueId());
                player.closeInventory();
                tell(player, "&aKit layout saved.");
            } else if (raw == 49) {
                event.setCancelled(true);
                editors.remove(player.getUniqueId());
                player.closeInventory();
                tell(player, "&eKit changes discarded.");
            } else if (raw == 53) {
                event.setCancelled(true);
                editors.remove(player.getUniqueId());
                player.closeInventory();
                playerKits.set(player.getUniqueId() + "." + kit, null);
                save(playerKits, playerKitsFile);
                tell(player, "&aDefault layout restored.");
            } else if (raw >= 41 && raw < 54) event.setCancelled(true);
            return;
        }

        int raw = event.getRawSlot();
        if (raw >= 9 || raw < 0 || event.isShiftClick()) {
            event.setCancelled(true);
            return;
        }
        if (raw == 4) {
            event.setCancelled(true);
            cleanupEditor(player);
            player.closeInventory();
            tell(player, "&eKit changes discarded.");
            return;
        }
        if (raw == 0 || raw == 8) {
            event.setCancelled(true);
            if (event.isRightClick()) {
                capturePagedEditorPage(player, event.getView().getTopInventory());
                int current = pagedEditorPages.getOrDefault(player.getUniqueId(), 0);
                int total = (pagedEditorLayouts.get(player.getUniqueId()).length + PAGED_EDITOR_SLOTS.length - 1)
                        / PAGED_EDITOR_SLOTS.length;
                int next = raw == 0 ? Math.max(0, current - 1) : Math.min(total - 1, current + 1);
                ItemStack[] workingLayout = pagedEditorLayouts.get(player.getUniqueId());
                player.closeInventory();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) openPagedEditor(player, kit, workingLayout, next);
                });
            } else if (raw == 0) {
                cleanupEditor(player);
                playerKits.set(player.getUniqueId() + "." + kit, null);
                save(playerKits, playerKitsFile);
                player.closeInventory();
                tell(player, "&aDefault layout restored.");
            } else {
                capturePagedEditorPage(player, event.getView().getTopInventory());
                ItemStack[] layout = pagedEditorLayouts.get(player.getUniqueId());
                saveEditor(player, kit, layout);
                cleanupEditor(player);
                player.closeInventory();
                tell(player, "&aKit layout saved.");
            }
        }
    }

    @EventHandler
    public void onEditorDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String kit = editors.get(player.getUniqueId());
        if (kit == null) return;
        if (kit.equals("vanilla")) {
            for (int slot : event.getRawSlots()) if (slot >= 41 && slot < 54) {
                event.setCancelled(true);
                return;
            }
            return;
        }
        for (int slot : event.getRawSlots()) {
            if (slot >= 9 || !isPagedEditorContentSlot(slot)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private boolean isPagedEditorContentSlot(int slot) {
        for (int contentSlot : PAGED_EDITOR_SLOTS) if (contentSlot == slot) return true;
        return false;
    }

    private void cleanupEditor(Player player) {
        UUID uuid = player.getUniqueId();
        editors.remove(uuid);
        pagedEditorLayouts.remove(uuid);
        pagedEditorPages.remove(uuid);
    }

    @EventHandler
    public void onEditorClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) cleanupEditor(player);
    }

    private void saveEditor(Player player, String kit, Inventory inv) {
        String path = player.getUniqueId() + "." + kit;
        List<ItemStack> contents = new ArrayList<>();
        for (int i=0;i<36;i++) contents.add(cloneItem(inv.getItem(i)));
        List<ItemStack> armor = new ArrayList<>();
        for (int i=36;i<40;i++) armor.add(cloneItem(inv.getItem(i)));
        playerKits.set(path + ".contents", contents);
        playerKits.set(path + ".armor", armor);
        playerKits.set(path + ".offhand", cloneItem(inv.getItem(40)));
        save(playerKits, playerKitsFile);
    }

    private void saveEditor(Player player, String kit, ItemStack[] layout) {
        String path = player.getUniqueId() + "." + kit;
        List<ItemStack> contents = new ArrayList<>();
        for (int i = 0; i < 36; i++) contents.add(cloneItem(layout[i]));
        List<ItemStack> armor = new ArrayList<>();
        for (int i = 36; i < 40; i++) armor.add(cloneItem(layout[i]));
        playerKits.set(path + ".contents", contents);
        playerKits.set(path + ".armor", armor);
        playerKits.set(path + ".offhand", cloneItem(layout[40]));
        save(playerKits, playerKitsFile);
    }

    private ItemStack[] getPlayerLayout(UUID uuid, String kit) {
        String path = uuid + "." + kit;
        if (playerKits.isConfigurationSection(path)) {
            ItemStack[] layout = new ItemStack[41];
            List<?> contents = playerKits.getList(path + ".contents");
            List<?> armor = playerKits.getList(path + ".armor");
            ItemStack[] storage = toItems(contents,36), gear=toItems(armor,4);
            System.arraycopy(storage,0,layout,0,36);
            System.arraycopy(gear,0,layout,36,4);
            layout[40]=playerKits.getItemStack(path + ".offhand");
            return layout;
        }
        return getDefaultLayout(kit);
    }

    private ItemStack[] getDefaultLayout(String kit) {
        ItemStack[] cached = defaultKitLayouts.get(kit);
        if (cached == null) return new ItemStack[41];

        ItemStack[] layout = new ItemStack[cached.length];
        for (int i = 0; i < cached.length; i++) layout[i] = cloneItem(cached[i]);
        return layout;
    }

    /** Builds a default inventory layout once when its YAML file is loaded. */
    private ItemStack[] buildDefaultLayout(YamlConfiguration kitConfig) {
        ItemStack[] layout = new ItemStack[41];
        List<Map<?, ?>> configured = kitConfig.getMapList("items");
        int next = 0;
        for (Map<?, ?> entry : configured) {
            ItemStack item = readConfiguredItem(entry);
            if (item == null) continue;
            int slot = entry.get("slot") instanceof Number n ? n.intValue() : next;
            if (slot >= 0 && slot < 36) layout[slot] = item;
            next = Math.max(next, slot + 1);
            while (next < 36 && layout[next] != null) next++;
        }

        List<Map<?, ?>> armor = kitConfig.getMapList("armor");
        int armorNext = 0;
        for (Map<?, ?> entry : armor) {
            ItemStack item = readConfiguredItem(entry);
            if (item == null) continue;
            int slot = entry.get("slot") instanceof Number n ? n.intValue() : armorNext;
            if (slot >= 0 && slot < 4) layout[36 + slot] = item;
            armorNext = Math.max(armorNext, slot + 1);
        }

        Object offhand = kitConfig.get("offhand");
        if (offhand instanceof Map<?, ?> map) layout[40] = readConfiguredItem(map);
        return layout;
    }

    private ItemStack readConfiguredItem(Map<?, ?> entry) {
        Object customItem = entry.get("custom-item");
        if (customItem != null && "GOLDEN_HEAD".equalsIgnoreCase(String.valueOf(customItem))) {
            return createGoldenHead();
        }
        Object materialValue = entry.get("material");
        if (materialValue == null) return null;
        Material material = Material.matchMaterial(String.valueOf(materialValue));
        if (material == null || material.isAir()) return null;
        int amount = entry.get("amount") instanceof Number n ? Math.max(1, n.intValue()) : 1;
        ItemStack item = new ItemStack(material, amount);
        Object enchantments = entry.get("enchantments");
        if (enchantments instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> enchant : map.entrySet()) {
                NamespacedKey key = NamespacedKey.minecraft(String.valueOf(enchant.getKey()).toLowerCase(Locale.ROOT));
                Enchantment type = Enchantment.getByKey(key);
                if (type != null && enchant.getValue() instanceof Number level) item.addUnsafeEnchantment(type, level.intValue());
            }
        }
        Object potionValue = entry.get("potion-type");
        if (potionValue != null && item.getItemMeta() instanceof PotionMeta potionMeta) {
            try {
                potionMeta.setBasePotionType(PotionType.valueOf(String.valueOf(potionValue).toUpperCase(Locale.ROOT)));
                item.setItemMeta(potionMeta);
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Unknown potion type in default kit configuration: " + potionValue);
            }
        }
        return item;
    }

    private ItemStack createGoldenHead() {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (!(head.getItemMeta() instanceof SkullMeta meta)) return head;

        meta.setOwnerProfile(Bukkit.createPlayerProfile("golden_steve"));
        meta.displayName(MINI_MESSAGE.deserialize("<gold>Golden Head"));
        meta.getPersistentDataContainer().set(
                new NamespacedKey(plugin, "golden_head"),
                PersistentDataType.BYTE,
                (byte) 1
        );
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        head.setItemMeta(meta);

        List<org.bukkit.potion.PotionEffect> effects = List.of(
                new PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION, 5 * 20, 2),
                new PotionEffect(org.bukkit.potion.PotionEffectType.ABSORPTION, 120 * 20, 0)
        );
        List<ConsumeEffect> consumeEffects = List.of(
                ConsumeEffect.applyStatusEffects(effects, 1.0f)
        );
        head.setData(
                DataComponentTypes.CONSUMABLE,
                Consumable.consumable()
                        .consumeSeconds(1.0f)
                        .addEffects(consumeEffects)
                        .hasConsumeParticles(false)
        );
        head.setData(
                DataComponentTypes.USE_COOLDOWN,
                UseCooldown.useCooldown(10.0f).build()
        );
        return head;
    }

    private List<String> getKitNames() {
        return new ArrayList<>(defaultKits.keySet());
    }
    private int defaultFirstTo(String kit) {
        return switch (normalizeKit(kit)) {
            case "pot", "nethop" -> 3;
            case "mace" -> 1;
            case "sword", "axe", "smp", "uhc", "vanilla" -> 2;
            default -> 2;
        };
    }

    private String normalizeKit(String kit) {
        String normalized = kit.toLowerCase(Locale.ROOT).replace(' ', '_');
        return normalized;
    }
    private String normalizeFormat(String format) { return format.toLowerCase(Locale.ROOT).replace(' ', '_'); }
    private boolean isBusy(UUID uuid) { return matches.containsKey(uuid) || editors.containsKey(uuid); }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (!matches.containsKey(player.getUniqueId())) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setDroppedExp(0);
        Bukkit.getScheduler().runTask(plugin, () -> handleDeath(player));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Match active = matches.get(id);
        if (active != null) {
            event.setRespawnLocation(active.first.equals(id) ? active.firstSpawn : active.secondSpawn);
            return;
        }
        if (playerState.contains("players." + id)) {
            String worldName = playerState.getString("players." + id + ".location.world");
            World world = worldName == null ? null : Bukkit.getWorld(worldName);
            if (world != null) event.setRespawnLocation(new Location(world,
                    playerState.getDouble("players." + id + ".location.x"),
                    playerState.getDouble("players." + id + ".location.y"),
                    playerState.getDouble("players." + id + ".location.z")));
            Bukkit.getScheduler().runTaskLater(plugin, () -> restoreSnapshot(event.getPlayer()), 1L);
        }
    }

    private boolean isQueueItem(ItemStack item) {
        if (item == null || item.getType() != Material.DIAMOND_SWORD || !item.hasItemMeta()) return false;
        Byte marker = item.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "duel_queue"), PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onQueueInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (!isQueueItem(item)) return;
        event.setCancelled(true);
        openQueueMenu(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onKitEditorInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        if (!isKitEditorItem(event.getItem())) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (isBusy(player.getUniqueId())) {
            tell(player, "&cYou cannot edit kits during a duel.");
            return;
        }
        openKitEditorMenu(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onQueueItemDrop(PlayerDropItemEvent event) {
        if (isQueueItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            event.getPlayer().updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onKitEditorItemDrop(PlayerDropItemEvent event) {
        if (isKitEditorItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            event.getPlayer().updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onQueueItemPlace(BlockPlaceEvent event) {
        if (isQueueItem(event.getItemInHand())) {
            event.setCancelled(true);
            event.getPlayer().updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onKitEditorItemPlace(BlockPlaceEvent event) {
        if (isKitEditorItem(event.getItemInHand())) {
            event.setCancelled(true);
            event.getPlayer().updateInventory();
        }
    }

    private static final String KIT_EDITOR_MENU_TITLE = "ᴋɪᴛ Eᴅɪᴛᴏʀ";

    private void openKitEditorMenu(Player player) {
        Inventory inventory = Bukkit.createInventory(null, 45, KIT_EDITOR_MENU_TITLE);
        ItemStack blackPane = menuPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack bluePane = menuPane(Material.BLUE_STAINED_GLASS_PANE);
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, blackPane.clone());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            int row = slot / 9, column = slot % 9;
            if (row == 0 || row == 2 || (row >= 1 && row <= 3 && (column == 0 || column == 8))) {
                inventory.setItem(slot, bluePane.clone());
            }
        }
        inventory.setItem(10, namedItem(Material.DIAMOND_SWORD, "&bSword"));
        inventory.setItem(12, namedItem(Material.DIAMOND_AXE, "&bAxe"));
        inventory.setItem(14, namedItem(Material.POTION, "&bDiaPot"));
        inventory.setItem(16, namedItem(Material.NETHERITE_HELMET, "&bNethOP"));
        inventory.setItem(28, namedItem(Material.ENDER_PEARL, "&bSMP"));
        inventory.setItem(30, namedItem(Material.ENCHANTED_GOLDEN_APPLE, "&bUHC"));
        inventory.setItem(32, namedItem(Material.MACE, "&bMace"));
        inventory.setItem(34, namedItem(Material.END_CRYSTAL, "&bVanilla"));
        inventory.setItem(40, coloredMenuItem(Material.BARRIER, "Close", ChatColor.RED));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onKitEditorMenuClick(InventoryClickEvent event) {
        if (!KIT_EDITOR_MENU_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 45) return;
        if (slot == 40) {
            player.closeInventory();
            return;
        }
        String kit = switch (slot) {
            case 10 -> "sword";
            case 12 -> "axe";
            case 14 -> "pot";
            case 16 -> "nethop";
            case 28 -> "smp";
            case 30 -> "uhc";
            case 32 -> "mace";
            case 34 -> "vanilla";
            default -> null;
        };
        if (kit == null || !defaultKits.containsKey(kit)) return;
        player.closeInventory();
        openEditor(player, kit);
    }

    @EventHandler
    public void onQueueMenuClick(InventoryClickEvent event) {
        if (!QUEUE_MENU_TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 45) return;
        if (slot == 39) { player.closeInventory(); return; }
        if (slot == 41) {
            openKitEditorMenu(player);
            return;
        }
        String kit = switch (slot) {
            case 10 -> "sword";
            case 12 -> "axe";
            case 14 -> "pot";
            case 16 -> "nethop";
            case 28 -> "smp";
            case 30 -> "uhc";
            case 32 -> "mace";
            case 34 -> "vanilla";
            default -> null;
        };
        if (kit == null || !defaultKits.containsKey(kit)) return;
        joinQueue(player, kit);
        if (isBusy(player.getUniqueId())) {
            player.closeInventory();
        } else {
            refreshQueueMenu(player);
        }
    }

    private void refreshQueueMenu(Player player) {
        if (!QUEUE_MENU_TITLE.equals(player.getOpenInventory().getTitle())) return;
        openQueueMenu(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        removeFromQueue(id);
        editors.remove(id);
        pending.remove(id);
        sidebars.remove(id);
        Match match = matches.get(id);
        if (match == null || match.finished) return;

        org.bukkit.scheduler.BukkitTask previous = disconnectTasks.remove(id);
        if (previous != null) previous.cancel();
        Player opponentAtDisconnect = Bukkit.getPlayer(match.opponent(id));
        if (opponentAtDisconnect != null && opponentAtDisconnect.isOnline()) {
            tell(opponentAtDisconnect, "&eYour opponent disconnected. Waiting 40 seconds for them to reconnect.");
        }
        final int[] remaining = {40};
        org.bukkit.scheduler.BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (matches.get(id) != match || match.finished) {
                disconnectTasks.remove(id);
                return;
            }
            Player opponent = Bukkit.getPlayer(match.opponent(id));
            if (opponent != null && opponent.isOnline()) {
                if (remaining[0] > 0) {
                    opponent.sendActionBar(MINI_MESSAGE.deserialize(
                            "<gold>相手を待機中... (" + remaining[0] + "秒)"));
                } else {
                    clearDuelActionBar(opponent);
                    finishMatch(match, match.opponent(id), "disconnect");
                    tell(opponent, "&cYour opponent did not reconnect within 40 seconds. You win the Duel.");
                }
            } else if (remaining[0] <= 0) {
                finishMatch(match, match.opponent(id), "disconnect");
            }
            remaining[0]--;
        }, 0L, 20L);
        disconnectTasks.put(id, task);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExpCooldownChange(PlayerExpCooldownChangeEvent event) {
        if (event.getNewCooldown() != 0) event.setNewCooldown(0);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        player.setExpCooldown(0);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            UUID id = player.getUniqueId();
            Match active = matches.get(id);
            if (active != null && !active.finished) {
                org.bukkit.scheduler.BukkitTask task = disconnectTasks.remove(id);
                if (task != null) task.cancel();
                Player opponent = Bukkit.getPlayer(active.opponent(id));
                if (opponent != null && opponent.isOnline()) {
                    clearDuelActionBar(opponent);
                    clearDuelActionBar(player);
                    prepareForRound(player, active.first.equals(id) ? active.firstSpawn : active.secondSpawn);
                    prepareForRound(opponent, active.first.equals(opponent.getUniqueId())
                            ? active.firstSpawn : active.secondSpawn);
                    giveKit(player, active.kit);
                    giveKit(opponent, active.kit);
                    active.roundResolving = false;
                    startRoundCountdown(active);
                    tell(player, "&aYou reconnected within 40 seconds. The Duel will resume.");
                    tell(opponent, "&aYour opponent reconnected. The Duel will resume.");
                }
                updateSidebar(player, active);
                if (opponent != null && opponent.isOnline()) updateSidebar(opponent, active);
                return;
            }
            updateSidebar(player, null);
            boolean hadSavedState = playerState.contains("players." + id);
            if (hadSavedState) restoreSnapshot(player);
            else giveLobbyItems(player);
        }, 20L);
    }

    public void shutdown() {
        for (Match match : new HashSet<>(matches.values())) {
            Player a = Bukkit.getPlayer(match.first), b = Bukkit.getPlayer(match.second);
            if (a != null) restoreSnapshot(a);
            if (b != null) restoreSnapshot(b);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (matches.containsKey(player.getUniqueId())) clearDuelActionBar(player);
        }
        matches.clear();
        busyArenas.clear();
        duelQueues.clear();
    }

    private void expireChallenges() {
        long now = System.currentTimeMillis();
        pending.entrySet().removeIf(entry -> {
            if (entry.getValue().expiresAt() > now) return false;
            Player target = Bukkit.getPlayer(entry.getKey());
            if (target != null) tell(target, "&fThat duel request expired.");
            return true;
        });
    }

    private ItemStack button(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lines = new ArrayList<>();
        for (String line : lore) lines.add(ChatColor.translateAlternateColorCodes('&', line));
        meta.setLore(lines);
        item.setItemMeta(meta);
        return item;
    }
    private ItemStack cloneItem(ItemStack item) { return item == null ? null : item.clone(); }
    private boolean save(YamlConfiguration config, File file) {
        try { config.save(file); return true; }
        catch (IOException ex) { plugin.getLogger().severe("Could not save " + file.getName() + ": " + ex.getMessage()); return false; }
    }
    private boolean tell(CommandSender sender, String message) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b[&bJPPVP&b] " + message));
        return true;
    }
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        List<String> choices = new ArrayList<>();
        if (name.equals("duel")) {
            if (args.length == 1) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!online.equals(sender)) choices.add(online.getName());
                }
            } else if (args.length == 2) {
                choices.addAll(getKitNames());
            } else if (args.length == 3) {
                choices.addAll(List.of("1", "2", "3", "4", "5"));
            }
        } else if (name.equals("arena")) {
            if (args.length == 1) {
                choices.addAll(List.of("help", "set", "list", "remove", "pos1", "pos2", "save"));
                choices.addAll(getKitNames());
            } else if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
                choices.addAll(getKitNames());
            } else if (args.length == 2 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("save"))) {
                choices.add("duel");
            } else if (args.length == 2 && getKitNames().contains(normalizeKit(args[0]))) {
                choices.addAll(existingArenaNames("duel", args[0]));
            } else if (args.length == 3 && args[0].equalsIgnoreCase("remove")) {
                choices.addAll(existingArenaNames("duel", args[1]));
            } else if (args.length == 3 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("save"))) {
                choices.addAll(getKitNames());
            } else if (args.length == 3 && getKitNames().contains(normalizeKit(args[0]))) {
                choices.addAll(List.of("pos1", "pos2", "spawn1", "spawn2", "save"));
            } else if (args.length == 4 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("save"))) {
                choices.addAll(existingArenaNames(args[1], args[2]));
            } else if (args.length == 5 && args[0].equalsIgnoreCase("set")) {
                choices.addAll(List.of("1", "2"));
            }
        } else if (name.equals("kit")) {
            if (args.length == 1) choices.addAll(List.of("list", "edit", "reset", "admin"));
            else if (args.length == 2 && args[0].equalsIgnoreCase("admin")) choices.add("kitroom");
            else if (args.length == 2) choices.addAll(getKitNames());
            else if (args.length == 3 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("kitroom"))
                choices.addAll(List.of("save", "category"));
            else if (args.length == 4 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("kitroom")
                    && args[2].equalsIgnoreCase("category")) choices.add("remove");
            else if (args.length == 5 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("kitroom")
                    && args[2].equalsIgnoreCase("category") && args[3].equalsIgnoreCase("remove"))
                choices.addAll(adminKitroom.categoryNames());
        } else if (name.equals("queue") && args.length == 1) choices.add("leave");
        String input = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return choices.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(input)).distinct().sorted().toList();
    }

    private List<String> existingArenaNames(String format, String kit) {
        String path = "arenas." + normalizeFormat(format) + "." + normalizeKit(kit);
        if (!arenas.isConfigurationSection(path)) return Collections.emptyList();
        return new ArrayList<>(arenas.getConfigurationSection(path).getKeys(false));
    }
}