package com.jppvp.mc;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Gives the player one cooldown-free spear jab after switching to a spear.
 * The temporary attack-speed modifier is synchronized to the client; the
 * server-side attack ticker is topped up while the free jab is armed.
 */
final class SpearSwapFixer implements Listener {
    private static final int FULL_ATTACK_TICKER = 100_000;
    private static final int DEFAULT_ARM_TICKS = 40;
    private static final double DEFAULT_ATTACK_SPEED_BOOST = 1000.0D;

    private final JavaPlugin plugin;
    private final NamespacedKey modifierKey;
    private final Map<UUID, Long> armedUntil = new HashMap<>();
    private final Set<UUID> modifierApplied = new HashSet<>();

    private long currentTick;
    private int armTicks;
    private double attackSpeedBoost;
    private boolean enabled;
    private boolean handSwapTriggers;

    private Method handleGetter;
    private Field attackTicker;
    private boolean tickerUnavailable;
    private final org.bukkit.scheduler.BukkitTask tickerTask;

    SpearSwapFixer(JavaPlugin plugin) {
        this.plugin = plugin;
        this.modifierKey = new NamespacedKey(plugin, "spear_swap_free_jab");
        reloadSettings();
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // Remove a possible leftover modifier from an earlier abnormal shutdown.
        for (Player player : Bukkit.getOnlinePlayers()) {
            clearModifier(player);
        }

        tickerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    void reloadSettings() {
        plugin.reloadConfig();
        enabled = plugin.getConfig().getBoolean("spear-swap-fixer.enabled", true);
        armTicks = Math.max(0, plugin.getConfig().getInt(
                "spear-swap-fixer.zero-cooldown-ticks", DEFAULT_ARM_TICKS));
        attackSpeedBoost = plugin.getConfig().getDouble(
                "spear-swap-fixer.attack-speed-boost", DEFAULT_ATTACK_SPEED_BOOST);
        handSwapTriggers = plugin.getConfig().getBoolean(
                "spear-swap-fixer.hand-swap-triggers", false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHotbarChange(PlayerItemHeldEvent event) {
        if (!enabled) return;

        Player player = event.getPlayer();
        ItemStack target = player.getInventory().getItem(event.getNewSlot());
        if (isSpear(target)) {
            arm(player);
        } else {
            disarm(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHandSwap(PlayerSwapHandItemsEvent event) {
        if (!enabled || !handSwapTriggers) return;

        Player player = event.getPlayer();
        if (isSpear(event.getMainHandItem())) {
            arm(player);
        } else {
            disarm(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwing(PlayerAnimationEvent event) {
        if (!enabled) return;

        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (!isArmed(id)) return;

        // Keep the attack available for the swing currently being processed.
        fillAttackTicker(player);
        armedUntil.remove(id);

        // Remove the client-visible boost after this swing has been processed.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && !isArmed(id)) {
                clearModifier(player);
            }
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        clearModifier(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        armedUntil.remove(id);
        clearModifier(event.getPlayer());
    }

    private void arm(Player player) {
        UUID id = player.getUniqueId();
        armedUntil.put(id, armTicks <= 0 ? Long.MAX_VALUE : currentTick + armTicks);
        applyModifier(player);
        fillAttackTicker(player);
    }

    private void disarm(Player player) {
        armedUntil.remove(player.getUniqueId());
        clearModifier(player);
    }

    private void tick() {
        currentTick++;

        for (UUID id : new HashSet<>(modifierApplied)) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                modifierApplied.remove(id);
                armedUntil.remove(id);
                continue;
            }
            if (!enabled || !isArmed(id)) {
                clearModifier(player);
            }
        }

        if (!enabled) return;

        for (UUID id : new HashSet<>(armedUntil.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                armedUntil.remove(id);
                continue;
            }
            if (isArmed(id)) {
                fillAttackTicker(player);
            } else {
                clearModifier(player);
            }
        }
    }

    private boolean isArmed(UUID id) {
        Long until = armedUntil.get(id);
        if (until == null) return false;
        if (currentTick > until) {
            armedUntil.remove(id);
            return false;
        }
        return true;
    }

    private boolean isSpear(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        Material material = item.getType();
        return material.name().endsWith("_SPEAR");
    }

    private void applyModifier(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attribute == null) return;

        if (hasModifier(attribute)) {
            modifierApplied.add(player.getUniqueId());
            return;
        }

        AttributeModifier modifier = new AttributeModifier(
                modifierKey,
                attackSpeedBoost,
                AttributeModifier.Operation.ADD_NUMBER,
                EquipmentSlotGroup.ANY
        );

        try {
            Method addTransient = AttributeInstance.class.getMethod(
                    "addTransientModifier", AttributeModifier.class);
            addTransient.invoke(attribute, modifier);
            modifierApplied.add(player.getUniqueId());
        } catch (NoSuchMethodException exception) {
            // Fallback for Bukkit implementations without transient modifiers.
            try {
                attribute.addModifier(modifier);
                modifierApplied.add(player.getUniqueId());
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Could not apply the temporary spear attack-speed modifier.");
            }
        } catch (ReflectiveOperationException | IllegalArgumentException exception) {
            plugin.getLogger().warning("Could not apply the temporary spear attack-speed modifier: "
                    + exception.getMessage());
        }
    }

    private void clearModifier(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attribute != null) {
            for (AttributeModifier modifier : new ArrayList<>(attribute.getModifiers())) {
                if (modifierKey.equals(modifier.getKey())) {
                    try {
                        attribute.removeModifier(modifier);
                    } catch (IllegalArgumentException ignored) {
                        // Already removed by the server.
                    }
                }
            }
        }
        modifierApplied.remove(player.getUniqueId());
    }

    private boolean hasModifier(AttributeInstance attribute) {
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (modifierKey.equals(modifier.getKey())) return true;
        }
        return false;
    }

    private void fillAttackTicker(Player player) {
        if (tickerUnavailable) return;
        try {
            if (attackTicker == null) {
                handleGetter = player.getClass().getMethod("getHandle");
                Object handle = handleGetter.invoke(player);
                for (Class<?> type = handle.getClass(); type != null; type = type.getSuperclass()) {
                    try {
                        Field candidate = type.getDeclaredField("attackStrengthTicker");
                        if (candidate.getType() != int.class) continue;
                        candidate.setAccessible(true);
                        attackTicker = candidate;
                        break;
                    } catch (NoSuchFieldException ignored) {
                        // Continue through the superclass hierarchy.
                    }
                }
                if (attackTicker == null) {
                    tickerUnavailable = true;
                    plugin.getLogger().info("Server attack ticker is not accessible; the client attack-speed modifier remains active.");
                    return;
                }
            }
            Object handle = handleGetter.invoke(player);
            attackTicker.setInt(handle, FULL_ATTACK_TICKER);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            tickerUnavailable = true;
            plugin.getLogger().info("Server attack ticker reflection is unavailable; using the client attack-speed modifier only.");
        }
    }

    void shutdown() {
        tickerTask.cancel();
        armedUntil.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            clearModifier(player);
        }
        modifierApplied.clear();
    }
}
