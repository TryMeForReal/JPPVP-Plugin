package com.jppvp.mc;

import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Shared, server-side projectile settings. Neutral defaults preserve vanilla
 * launch velocity and flight behavior until an administrator changes config.
 */
final class ProjectilePhysics implements Listener {
    private final JavaPlugin plugin;

    private boolean pearlEnabled;
    private double pearlSpeed;
    private double pearlYBoost;
    private double pearlAntiGravity;

    private boolean windChargeEnabled;
    private double windChargeSpeed;
    private double windChargeYBoost;
    private double windChargeAntiGravity;

    ProjectilePhysics(JavaPlugin plugin) {
        this.plugin = plugin;
        reloadSettings();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    void reloadSettings() {
        pearlEnabled = plugin.getConfig().getBoolean("projectiles.pearl.enabled", true);
        pearlSpeed = clamp(plugin.getConfig().getDouble("projectiles.pearl.speed-multiplier", 1.0), 0.0, 3.0);
        pearlYBoost = clamp(plugin.getConfig().getDouble("projectiles.pearl.y-boost", 0.0), -1.0, 1.0);
        pearlAntiGravity = clamp(plugin.getConfig().getDouble("projectiles.pearl.anti-gravity", 0.0), 0.0, 0.05);

        windChargeEnabled = plugin.getConfig().getBoolean("projectiles.wind-charge.enabled", true);
        windChargeSpeed = clamp(plugin.getConfig().getDouble("projectiles.wind-charge.speed-multiplier", 1.0), 0.0, 3.0);
        windChargeYBoost = clamp(plugin.getConfig().getDouble("projectiles.wind-charge.y-boost", 0.0), -1.0, 1.0);
        windChargeAntiGravity = clamp(plugin.getConfig().getDouble("projectiles.wind-charge.anti-gravity", 0.0), 0.0, 0.05);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        Projectile projectile = event.getEntity();
        if (!(projectile.getShooter() instanceof Player)) return;

        if (projectile instanceof EnderPearl) {
            if (pearlEnabled) apply(projectile, pearlSpeed, pearlYBoost, pearlAntiGravity);
        } else if (projectile instanceof WindCharge) {
            if (windChargeEnabled) apply(projectile, windChargeSpeed, windChargeYBoost, windChargeAntiGravity);
        }
    }

    private void apply(Projectile projectile, double speed, double yBoost, double antiGravity) {
        Vector velocity = projectile.getVelocity().multiply(speed);
        velocity.setY(velocity.getY() + yBoost);
        projectile.setVelocity(velocity);

        if (antiGravity <= 0.0) return;
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!projectile.isValid() || projectile.isDead()) {
                    cancel();
                    return;
                }
                Vector current = projectile.getVelocity();
                current.setY(current.getY() + antiGravity);
                projectile.setVelocity(current);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
