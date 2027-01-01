package com.jppvp.mc;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerListPingEvent;
import org.bukkit.plugin.java.JavaPlugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.flattener.FlattenerListener;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * Formats the server-list MOTD and centers each line using Minecraft's default
 * font advance widths rather than counting visible characters or color codes.
 */
public final class ServerListMotd implements Listener {
    private static final int TARGET_WIDTH = 262;
    private static final int SPACE_WIDTH = 4;
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final ComponentFlattener FLATTENER = ComponentFlattener.textOnly();
    private static final LegacyComponentSerializer LEGACY_AMPERSAND =
            LegacyComponentSerializer.legacyAmpersand();
    private static final LegacyComponentSerializer LEGACY_SECTION =
            LegacyComponentSerializer.legacySection();

    // Minecraft default-font advances for ASCII code points 32..126.
    private static final int[] REGULAR_WIDTHS = {
        4,2,4,6,6,6,6,2,4,4,4,6,2,6,2,6,6,6,6,6,6,6,6,6,6,6,2,2,5,6,5,6,
        7,6,6,6,6,6,6,6,6,4,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,4,6,4,6,6,
        3,6,6,6,6,6,5,6,6,2,6,5,3,6,6,6,6,6,6,6,4,6,6,6,6,6,6,4,2,4,7
    };
    private static final int[] BOLD_WIDTHS = {
        5,3,5,7,7,7,7,3,5,5,5,7,3,7,3,7,7,7,7,7,7,7,7,7,7,7,3,3,6,7,6,7,
        8,7,7,7,7,7,7,7,7,5,7,7,7,7,7,7,7,7,7,7,7,7,7,7,7,7,7,5,7,5,7,7,
        4,7,7,7,7,7,6,7,7,3,7,6,4,7,7,7,7,7,7,7,5,7,7,7,7,7,7,5,3,5,8
    };

    private final JavaPlugin plugin;
    private final File configFile;
    private YamlConfiguration config;

    public ServerListMotd(JavaPlugin plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "config/motd.yml");
        reload();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void reload() {
        File directory = configFile.getParentFile();
        if (!directory.exists() && !directory.mkdirs()) {
            plugin.getLogger().severe("Could not create config directory for motd.yml.");
        }
        if (!configFile.exists()) {
            plugin.saveResource("config/motd.yml", false);
        }
        config = YamlConfiguration.loadConfiguration(configFile);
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
                    .replace("#888888", "#FFFFFF").replace("#999999", "#FFFFFF");
            if (!normalized.equals(value)) {
                config.set(key, normalized);
                changed = true;
            }
        }
        if (changed) {
            try { config.save(configFile); }
            catch (java.io.IOException exception) {
                plugin.getLogger().warning("Could not normalize MOTD colors: " + exception.getMessage());
            }
        }
    }

    @EventHandler
    public void onServerListPing(ServerListPingEvent event) {
        List<String> configuredLines = config.getStringList("motd.lines");
        if (configuredLines.isEmpty()) {
            return;
        }

        List<String> output = new ArrayList<>(2);
        for (int i = 0; i < Math.min(2, configuredLines.size()); i++) {
            String configuredLine = configuredLines.get(i);
            Component component = configuredLine.indexOf('<') >= 0
                    ? MINI_MESSAGE.deserialize(configuredLine)
                    : LEGACY_AMPERSAND.deserialize(configuredLine);
            String legacyLine = LEGACY_SECTION.serialize(component);
            output.add(centerLine(component, legacyLine));
        }

        event.setMotd(String.join("\n", output));
    }

    private String centerLine(Component component, String legacyLine) {
        double width = measureWidth(component);
        if (width >= TARGET_WIDTH) {
            return legacyLine;
        }

        // Minecraft's default-font space is 4 pixels wide. Choose the nearest
        // whole-space offset, keeping the remaining centering error below 2 px.
        int spaces = Math.max(0, (int) Math.round(
                (TARGET_WIDTH - width) / (2.0 * SPACE_WIDTH)));
        return "\u00A7r" + " ".repeat(spaces) + legacyLine;
    }

    private double measureWidth(Component component) {
        WidthCounter counter = new WidthCounter();
        FLATTENER.flatten(component, counter);
        return counter.width;
    }

    private static final class WidthCounter implements FlattenerListener {
        private final Deque<Boolean> boldStack = new ArrayDeque<>();
        private double width;
        private boolean bold;

        @Override
        public void pushStyle(Style style) {
            boldStack.push(bold);
            TextDecoration.State decoration = style.decoration(TextDecoration.BOLD);
            if (decoration == TextDecoration.State.TRUE) {
                bold = true;
            } else if (decoration == TextDecoration.State.FALSE) {
                bold = false;
            }
        }

        @Override
        public void component(String text) {
            for (int i = 0; i < text.length();) {
                int codePoint = text.codePointAt(i);
                i += Character.charCount(codePoint);
                if (codePoint >= 32 && codePoint <= 126) {
                    width += (bold ? BOLD_WIDTHS : REGULAR_WIDTHS)[codePoint - 32];
                } else if (!Character.isISOControl(codePoint)) {
                    width += bold ? 7 : 6;
                }
            }
        }

        @Override
        public void popStyle(Style style) {
            if (!boldStack.isEmpty()) {
                bold = boldStack.pop();
            }
        }
    }
}
