package com.jppvp.mc;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Handles the meteor ban sequence for JPPVP without spawning armor stands.
 */
public final class BanAnimation {
    private final Main plugin;

    public BanAnimation(Main plugin) {
        this.plugin = plugin;
    }

    public void play(Player target, Runnable onComplete) {
        Location base = target.getLocation().clone();
        World world = base.getWorld();
        if (world == null) {
            if (target.isOnline()) onComplete.run();
            return;
        }

        List<Entity> spawned = new ArrayList<>();
        Map<Block, BlockState> originalBlocks = new LinkedHashMap<>();

        new BukkitRunnable() {
            private int tick = 0;
            private BlockDisplay meteor;

            @Override
            public void run() {
                if (!target.isOnline() || !world.equals(target.getWorld())) {
                    restoreBlocks(originalBlocks);
                    cleanup(spawned);
                    cancel();
                    if (target.isOnline()) onComplete.run();
                    return;
                }

                if (tick == 5) {
                    Location start = base.clone().add(0, 18, 0);
                    meteor = world.spawn(start, BlockDisplay.class, display -> {
                        display.setBlock(Material.MAGMA_BLOCK.createBlockData());
                        display.setGlowing(true);
                        display.setViewRange(2.0f);
                    });
                    spawned.add(meteor);
                    world.playSound(base, Sound.BLOCK_BEACON_POWER_SELECT, 1.2f, 0.65f);
                }

                if (meteor != null && meteor.isValid() && tick >= 5 && tick <= 49) {
                    double progress = (tick - 5) / 44.0;
                    Location next = base.clone().add(0, 18.0 * (1.0 - progress), 0);
                    meteor.teleport(next);

                    Location trail = next.clone().add(0, 0.5, 0);
                    world.spawnParticle(Particle.FLAME, trail, 12, 0.35, 0.35, 0.35, 0.025);
                    world.spawnParticle(Particle.LAVA, trail, 3, 0.25, 0.25, 0.25, 0.0);
                    world.spawnParticle(Particle.SMOKE, trail, 8, 0.3, 0.3, 0.3, 0.02);
                }

                if (tick == 49) {
                    if (meteor != null && meteor.isValid()) {
                        meteor.remove();
                    }
                    Location impact = base.clone().add(0, 1, 0);
                    world.spawnParticle(Particle.EXPLOSION, impact, 2);
                    world.spawnParticle(Particle.FLAME, impact, 65, 1.0, 0.6, 1.0, 0.08);
                    world.spawnParticle(Particle.LAVA, impact, 24, 0.8, 0.4, 0.8, 0.0);
                    world.spawnParticle(Particle.CLOUD, impact, 40, 0.9, 0.5, 0.9, 0.12);
                    world.playSound(base, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.75f);
                    world.playSound(base, Sound.ITEM_MACE_SMASH_GROUND, 1.0f, 0.65f);

                    // Scatter temporary magma and blackstone debris around the impact.
                    ThreadLocalRandom random = ThreadLocalRandom.current();
                    int debrisCount = 14 + random.nextInt(7);
                    for (int i = 0; i < debrisCount; i++) {
                        double angle = random.nextDouble(0.0, Math.PI * 2.0);
                        double radius = random.nextDouble(1.4, 3.8);
                        double x = Math.cos(angle) * radius;
                        double z = Math.sin(angle) * radius;
                        int blockX = base.getBlockX() + (int) Math.floor(x);
                        int blockZ = base.getBlockZ() + (int) Math.floor(z);
                        int blockY = base.getBlockY() - 1;
                        Block block = world.getBlockAt(blockX, blockY, blockZ);
                        if (originalBlocks.containsKey(block)) continue;
                        originalBlocks.put(block, block.getState());
                        Material debrisMaterial = random.nextBoolean()
                                ? Material.MAGMA_BLOCK : Material.BLACKSTONE;
                        block.setType(debrisMaterial, false);
                    }

                    for (Player viewer : world.getPlayers()) {
                        if (viewer.getLocation().distanceSquared(base) <= 32 * 32) {
                            Vector away = viewer.getLocation().toVector()
                                    .subtract(base.toVector()).normalize().multiply(0.15);
                            away.setY(0.12);
                            viewer.setVelocity(viewer.getVelocity().add(away));
                        }
                    }
                }

                if (tick >= 80) {
                    restoreBlocks(originalBlocks);
                    cleanup(spawned);
                    cancel();
                    if (target.isOnline()) onComplete.run();
                    return;
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void restoreBlocks(Map<Block, BlockState> originalBlocks) {
        for (BlockState state : originalBlocks.values()) {
            state.update(true, false);
        }
        originalBlocks.clear();
    }

    private void cleanup(List<Entity> entities) {
        for (Entity entity : entities) {
            if (entity.isValid()) entity.remove();
        }
    }
}
