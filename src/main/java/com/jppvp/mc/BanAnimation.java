package com.jppvp.mc;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Handles the visual ban sequence for JPPVP.
 */
public final class BanAnimation {
    private final Main plugin;

    public BanAnimation(Main plugin) {
        this.plugin = plugin;
    }

    public void play(Player target, Runnable onComplete) {
        Location base = target.getLocation().clone();
        World world = base.getWorld();
        if (world == null) return;

        ArmorStand replica = world.spawn(base, ArmorStand.class, stand -> {
            stand.setAI(false);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.setArms(true);
            stand.setBasePlate(false);
            stand.setCustomName("§c● §4§l" + target.getName() + " BANNED §c●");
            stand.setCustomNameVisible(true);
            stand.getEquipment().setHelmet(playerHead(target));
            stand.getEquipment().setChestplate(copy(target.getInventory().getChestplate()));
            stand.getEquipment().setLeggings(copy(target.getInventory().getLeggings()));
            stand.getEquipment().setBoots(copy(target.getInventory().getBoots()));
            stand.getEquipment().setItemInMainHand(copy(target.getInventory().getItemInMainHand()));
            stand.getEquipment().setItemInOffHand(copy(target.getInventory().getItemInOffHand()));
        });

        List<Entity> spawned = new ArrayList<>();
        spawned.add(replica);

        new BukkitRunnable() {
            int tick = 0;
            ItemDisplay mace;

            @Override
            public void run() {
                if (!replica.isValid()) {
                    cleanup(spawned);
                    cancel();
                    if (target.isOnline()) onComplete.run();
                    return;
                }

                if (tick == 4) {
                    Location start = base.clone().add(0, 12, 0);
                    mace = world.spawn(start, ItemDisplay.class, display -> {
                        display.setItemStack(new ItemStack(Material.MACE));
                        display.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                        display.setRotation(0, 0);
                    });
                    spawned.add(mace);
                    world.playSound(base, Sound.BLOCK_BEACON_POWER_SELECT, 1.2f, 0.7f);
                }

                if (tick >= 4 && tick <= 24 && mace != null && mace.isValid()) {
                    double progress = (tick - 4) / 20.0;
                    Location next = base.clone().add(0, 12.0 * (1.0 - progress), 0);
                    mace.teleport(next);
                }

                if (tick == 24) {
                    world.spawnParticle(Particle.EXPLOSION, base.clone().add(0, 1, 0), 1);
                    world.spawnParticle(Particle.BLOCK, base.clone().add(0, 1, 0), 45,
                            0.8, 0.6, 0.8, Material.BONE_BLOCK.createBlockData());
                    world.spawnParticle(Particle.CLOUD, base.clone().add(0, 1, 0), 35, 0.8, 0.5, 0.8, 0.15);
                    world.playSound(base, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.8f);
                    world.playSound(base, Sound.ITEM_MACE_SMASH_GROUND, 1.2f, 0.8f);
                    for (Player viewer : world.getPlayers()) {
                        if (viewer.getLocation().distanceSquared(base) <= 32 * 32) {
                            Vector away = viewer.getLocation().toVector().subtract(base.toVector()).normalize().multiply(0.15);
                            away.setY(0.12);
                            viewer.setVelocity(viewer.getVelocity().add(away));
                        }
                    }
                }

                if (tick >= 80) {
                    cleanup(spawned);
                    cancel();
                    if (target.isOnline()) onComplete.run();
                    return;
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private ItemStack playerHead(Player player) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(player);
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private void cleanup(List<Entity> entities) {
        for (Entity entity : entities) {
            if (entity.isValid()) entity.remove();
        }
    }
}
