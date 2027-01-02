package com.jppvp.mc;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;

/**
 * Bukkit-native FasterCrystals-style interaction optimization.
 * No PacketEvents or other runtime dependency is required.
 */
final class CrystalOptimizer implements Listener {
    private static final double BREAK_REACH = 4.5D;
    private static final double RAY_SIZE = 0.25D;

    private final JavaPlugin plugin;
    private final NamespacedKey toggleKey;
    private final Map<UUID, Long> lastBreakTick = new HashMap<>();
    private boolean enabled;
    private boolean fastBreak;
    private boolean fastPlace;
    private double breakReach;

    CrystalOptimizer(JavaPlugin plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "faster_crystals_enabled");
        reloadSettings();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void reloadSettings() {
        enabled = plugin.getConfig().getBoolean("faster-crystals.enabled", true);
        fastBreak = plugin.getConfig().getBoolean("faster-crystals.fast-break", true);
        fastPlace = plugin.getConfig().getBoolean("faster-crystals.fast-place", true);
        breakReach = Math.max(2.0D, Math.min(6.0D,
                plugin.getConfig().getDouble("faster-crystals.break-reach", BREAK_REACH)));
    }

    boolean isEnabledFor(Player player) {
        Byte stored = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        return stored == null ? plugin.getConfig().getBoolean("faster-crystals.default-enabled", true)
                : stored.byteValue() != 0;
    }

    void setEnabledFor(Player player, boolean value) {
        player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE,
                (byte) (value ? 1 : 0));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent event) {
        if (!enabled || !fastBreak) return;

        Player player = event.getPlayer();
        if (!isEnabledFor(player) || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;

        RayTraceResult trace = player.getWorld().rayTraceEntities(
                player.getEyeLocation(), player.getEyeLocation().getDirection(),
                breakReach, RAY_SIZE,
                entity -> entity instanceof EnderCrystal && entity.isValid());
        if (trace == null || !(trace.getHitEntity() instanceof EnderCrystal crystal)) return;

        long tick = player.getWorld().getFullTime();
        Long previous = lastBreakTick.put(player.getUniqueId(), tick);
        if (previous != null && previous == tick) return;

        // Recreate the vanilla crystal blast through Bukkit's cancellable explosion pipeline.
        player.getWorld().createExplosion(crystal.getLocation(), 6.0F, false, true, player);
        if (crystal.isValid()) crystal.remove();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrystalInteract(PlayerInteractEntityEvent event) {
        if (!enabled || !fastPlace || event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        if (!isEnabledFor(player)) return;

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType() != Material.END_CRYSTAL) return;
        if (!(event.getRightClicked() instanceof EnderCrystal clicked) || !clicked.isValid()) return;

        Block base = clicked.getLocation().getBlock().getRelative(0, -1, 0);
        if (base.getType() != Material.OBSIDIAN && base.getType() != Material.BEDROCK) return;

        Block air = base.getRelative(0, 1, 0);
        if (!air.isPassable() || !air.getRelative(0, 1, 0).isPassable()) return;

        // Avoid duplicate crystals when two interaction packets arrive close together.
        boolean occupied = base.getWorld().getNearbyEntities(
                base.getLocation().add(0.5D, 1.0D, 0.5D), 0.8D, 1.2D, 0.8D,
                entity -> entity != clicked && entity instanceof EnderCrystal && entity.isValid()).size() > 0;
        if (occupied) return;

        event.setCancelled(true);
        base.getWorld().spawnEntity(
                base.getLocation().add(0.5D, 1.0D, 0.5D), EntityType.END_CRYSTAL);
        if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
            held.setAmount(held.getAmount() - 1);
        }
    }

    void shutdown() {
        lastBreakTick.clear();
    }
}
