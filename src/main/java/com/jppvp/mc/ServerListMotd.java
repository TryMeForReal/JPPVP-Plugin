package com.jppvp.mc;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerListPingEvent;
import org.bukkit.plugin.java.JavaPlugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * Formats the server-list MOTD and centers each line using Minecraft's default
 * font advance widths rather than counting visible characters or color codes.
 */
public final class ServerListMotd implements Listener {
    private static final int TARGET_WIDTH = 270;
    private static final int SPACE_WIDTH = 4;
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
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
            output.add(centerLine(legacyLine));
        }

        event.setMotd(String.join("\n", output));
    }

    private String centerLine(String legacyLine) {
        int width = measureWidth(legacyLine);
        if (width >= TARGET_WIDTH) {
            return legacyLine;
        }

        // A space is 4 pixels wide in Minecraft's default font. Rounding to
        // the nearest space gives the smallest possible centering error.
        int spaces = Math.max(0, (int) Math.round(
                (TARGET_WIDTH - (double) width) / (2.0 * SPACE_WIDTH)));
        return "\u00A7r" + " ".repeat(spaces) + legacyLine;
    }

    private int measureWidth(String text) {
        int width = 0;
        boolean bold = false;

        for (int i = 0; i < text.length();) {
            char current = text.charAt(i);
            if (current == '\u00A7' && i + 1 < text.length()) {
                char format = Character.toLowerCase(text.charAt(i + 1));
                if (format == 'l') {
                    bold = true;
                } else if (format == 'r' || isColorCode(format)) {
                    bold = false;
                }
                i += 2;
                continue;
            }

            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            if (codePoint >= 32 && codePoint <= 126) {
                width += (bold ? BOLD_WIDTHS : REGULAR_WIDTHS)[codePoint - 32];
            } else if (!Character.isISOControl(codePoint)) {
                // Match AdvancedServerList's fallback for glyphs outside its
                // bundled ASCII width table.
                width += bold ? 7 : 6;
            }
        }
        return width;
    }

    private boolean isColorCode(char code) {
        return (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f');
    }
}
