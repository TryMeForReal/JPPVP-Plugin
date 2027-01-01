package com.jppvp.mc;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Vanilla-only administrator Kitroom. Categories and their items are stored
 * independently from player kit layouts.
 */
final class AdminKitroom implements Listener {
    private static final String MAIN_TITLE = "JPPVP Admin Kitroom";
    private static final String CATEGORY_TITLE_PREFIX = "JPPVP Admin Kitroom: ";
    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration data;

    AdminKitroom(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kitroom.yml");
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void reload() {
        data = YamlConfiguration.loadConfiguration(file);
    }

    boolean handle(Player player, String[] args) {
        if (!player.hasPermission("jppvp.admin")) {
            player.sendMessage(color("&cYou do not have permission."));
            return true;
        }
        if (args.length == 3) {
            openMain(player);
            return true;
        }
        if (args.length == 4 && args[3].equalsIgnoreCase("save")) {
            saveCurrent(player);
            return true;
        }
        if (args.length == 5 && args[3].equalsIgnoreCase("category")
                && args[4].equalsIgnoreCase("remove")) {
            player.sendMessage(color("&cUsage: /kit admin kitroom category remove <name>"));
            return true;
        }
        if (args.length == 6 && args[3].equalsIgnoreCase("category")
                && args[4].equalsIgnoreCase("remove")) {
            removeCategory(player, args[5]);
            return true;
        }
        player.sendMessage(color("&cUsage: /kit admin kitroom [save|category remove <name>]"));
        return true;
    }

    private void openMain(Player player) {
        reload();
        Inventory inventory = Bukkit.createInventory(null, 54, MAIN_TITLE);
        ConfigurationSection categories = data.getConfigurationSection("categories");
        if (categories != null) {
            for (String name : categories.getKeys(false)) {
                int slot = data.getInt("categories." + name + ".slot", -1);
                ItemStack icon = data.getItemStack("categories." + name + ".icon");
                if (slot >= 0 && slot < inventory.getSize() && icon != null) {
                    inventory.setItem(slot, icon.clone());
                }
            }
        }
        player.openInventory(inventory);
    }

    private void openCategory(Player player, String category) {
        Inventory inventory = Bukkit.createInventory(null, 54, CATEGORY_TITLE_PREFIX + category);
        List<?> items = data.getList("categories." + category + ".items");
        if (items != null) {
            for (int i = 0; i < Math.min(items.size(), inventory.getSize()); i++) {
                if (items.get(i) instanceof ItemStack item) inventory.setItem(i, item.clone());
            }
        }
        player.openInventory(inventory);
    }

    private void saveCurrent(Player player) {
        Inventory inventory = player.getOpenInventory().getTopInventory();
        String title = player.getOpenInventory().getTitle();
        if (MAIN_TITLE.equals(title)) {
            int saved = 0;
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack item = inventory.getItem(slot);
                String category = categoryFromItem(item);
                if (category == null) continue;
                if (!isValidCategory(category)) {
                    player.sendMessage(color("&cInvalid category name in slot " + slot + "."));
                    continue;
                }
                String path = "categories." + category;
                data.set(path + ".slot", slot);
                data.set(path + ".icon", item.clone());
                if (!data.isList(path + ".items")) data.set(path + ".items", new ArrayList<ItemStack>());
                saved++;
            }
            if (saveData()) {
                player.sendMessage(color("&aKitroom categories saved: &f" + saved));
                openMain(player);
            }
            return;
        }

        if (title.startsWith(CATEGORY_TITLE_PREFIX)) {
            String category = title.substring(CATEGORY_TITLE_PREFIX.length());
            if (!data.isConfigurationSection("categories." + category)) {
                player.sendMessage(color("&cThat category no longer exists."));
                openMain(player);
                return;
            }
            List<ItemStack> items = new ArrayList<>();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack item = inventory.getItem(slot);
                items.add(item == null || item.getType().isAir() ? null : item.clone());
            }
            data.set("categories." + category + ".items", items);
            if (saveData()) {
                player.sendMessage(color("&aSaved items in category &f" + category + "&a."));
                openMain(player);
            }
            return;
        }
        player.sendMessage(color("&cOpen the admin Kitroom before using save."));
    }

    private void removeCategory(Player player, String category) {
        if (!isValidCategory(category)) {
            player.sendMessage(color("&cInvalid category name."));
            return;
        }
        reload();
        String path = "categories." + category;
        if (!data.isConfigurationSection(path)) {
            player.sendMessage(color("&cCategory &f" + category + " &cdoes not exist."));
            return;
        }
        data.set(path, null);
        if (saveData()) {
            player.sendMessage(color("&aRemoved category &f" + category
                    + " &aand all items registered in it."));
            openMain(player);
        }
    }

    @EventHandler
    public void onMainClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!MAIN_TITLE.equals(event.getView().getTitle())) return;
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        ItemStack clicked = event.getCurrentItem();
        String category = categoryFromItem(clicked);
        if (category == null || !data.isConfigurationSection("categories." + category)) return;
        event.setCancelled(true);
        openCategory(player, category);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // No in-memory editor state is retained between sessions.
    }

    private String categoryFromItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return null;
        String displayName = ChatColor.stripColor(meta.getDisplayName());
        if (displayName == null) return null;
        int marker = displayName.lastIndexOf('#');
        if (marker < 0 || marker == displayName.length() - 1) return null;
        return displayName.substring(marker + 1).trim();
    }

    private boolean isValidCategory(String category) {
        return category != null && !category.isBlank() && category.length() <= 32
                && !category.contains(".") && !category.contains("#");
    }

    private boolean saveData() {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                plugin.getLogger().severe("Could not create Kitroom data directory.");
                return false;
            }
            data.save(file);
            return true;
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save kitroom.yml: " + exception.getMessage());
            return false;
        }
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message);
    }
}
