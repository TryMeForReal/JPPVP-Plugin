package com.jppvp.mc;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Handles the meteor ban sequence for JPPVP without spawning armor stands.
 */
public final class BanAnimation {
    private static final class MagmaShard {
        private final BlockDisplay display;
        private final Vector velocity;
        private int age;

        private MagmaShard(BlockDisplay display, Vector velocity) {
            this.display = display;
            this.velocity = velocity;
        }
    }

    private final Main plugin;
    private final CameraShake cameraShake;

    public BanAnimation(Main plugin) {
        this.plugin = plugin;
        this.cameraShake = new CameraShake(plugin.getLogger());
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
        Map<Block, Material> temporaryMaterials = new LinkedHashMap<>();
        Map<UUID, float[]> cameraOffsets = new LinkedHashMap<>();
        List<MagmaShard> magmaShards = new ArrayList<>();

        new BukkitRunnable() {
            private int tick = 0;
            private BlockDisplay meteor;

            @Override
            public void run() {
                if (!target.isOnline() || !world.equals(target.getWorld())) {
                    resetCameraShake(cameraOffsets);
                    restoreBlocks(originalBlocks, temporaryMaterials);
                    cleanup(spawned);
                    cancel();
                    if (target.isOnline()) onComplete.run();
                    return;
                }

                updateCameraShake(world, base, tick, cameraOffsets);
                updateMagmaShards(magmaShards);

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

                    // Burst many small magma-block displays outward on impact.
                    spawnMagmaShards(world, impact, spawned, magmaShards);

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
                        temporaryMaterials.put(block, debrisMaterial);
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
                    resetCameraShake(cameraOffsets);
                    restoreBlocks(originalBlocks, temporaryMaterials);
                    cleanup(spawned);
                    cancel();
                    if (target.isOnline()) onComplete.run();
                    return;
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void spawnMagmaShards(World world, Location impact,
                                   List<Entity> spawned, List<MagmaShard> shards) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int count = 30 + random.nextInt(11);
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble(0.0, Math.PI * 2.0);
            double horizontalSpeed = random.nextDouble(0.16, 0.42);
            double verticalSpeed = random.nextDouble(0.22, 0.58);
            Vector velocity = new Vector(
                    Math.cos(angle) * horizontalSpeed,
                    verticalSpeed,
                    Math.sin(angle) * horizontalSpeed);

            float scale = (float) random.nextDouble(0.22, 0.52);
            Location spawnAt = impact.clone().add(
                    random.nextDouble(-0.45, 0.45),
                    random.nextDouble(-0.15, 0.35),
                    random.nextDouble(-0.45, 0.45));
            BlockDisplay shard = world.spawn(spawnAt, BlockDisplay.class, display -> {
                display.setBlock(Material.MAGMA_BLOCK.createBlockData());
                display.setGlowing(true);
                display.setViewRange(2.0f);
                display.setTransformation(new Transformation(
                        new Vector3f(-scale / 2.0f, -scale / 2.0f, -scale / 2.0f),
                        new AxisAngle4f(),
                        new Vector3f(scale, scale, scale),
                        new AxisAngle4f()));
            });
            spawned.add(shard);
            shards.add(new MagmaShard(shard, velocity));
        }
    }

    private void updateMagmaShards(List<MagmaShard> shards) {
        var iterator = shards.iterator();
        while (iterator.hasNext()) {
            MagmaShard shard = iterator.next();
            if (!shard.display.isValid() || shard.age++ >= 28) {
                if (shard.display.isValid()) shard.display.remove();
                iterator.remove();
                continue;
            }

            shard.velocity.setY(shard.velocity.getY() - 0.035);
            shard.display.teleport(shard.display.getLocation().add(shard.velocity));
        }
    }

    private void updateCameraShake(World world, Location center, int tick,
                                   Map<UUID, float[]> previousOffsets) {
        if (!cameraShake.isAvailable()) return;

        if (tick > 65) {
            resetCameraShake(previousOffsets);
            return;
        }
        if (tick < 5) return;

        java.util.Set<UUID> updated = new java.util.HashSet<>();
        double progress = Math.min(1.0, (tick - 5) / 44.0);

        double amplitude;
        if (tick < 49) {
            amplitude = 0.35 + progress * 0.85;
        } else if (tick <= 52) {
            amplitude = 3.2;
        } else {
            amplitude = 3.2 * Math.max(0.0, 1.0 - (tick - 52) / 13.0);
        }

        double phase = (tick - 5) * 1.7;
        for (Player viewer : world.getPlayers()) {
            double distanceSquared = viewer.getLocation().distanceSquared(center);
            if (distanceSquared > 32.0 * 32.0) continue;

            double distanceFactor = Math.max(0.2,
                    1.0 - Math.sqrt(distanceSquared) / 40.0);
            float yawOffset = (float) (Math.sin(phase) * amplitude * distanceFactor);
            float pitchOffset = (float) (Math.cos(phase * 0.83) * amplitude
                    * 0.65 * distanceFactor);

            UUID id = viewer.getUniqueId();
            float[] previous = previousOffsets.get(id);
            if (previous == null) previous = new float[] {0.0f, 0.0f};

            // Send only the difference from the previous shake offset. Since the
            // packet uses relative rotation, the viewer can still move their mouse
            // and walk normally while the camera receives the shake.
            cameraShake.sendRelativeRotation(
                    viewer, yawOffset - previous[0], pitchOffset - previous[1]);
            previousOffsets.put(id, new float[] {yawOffset, pitchOffset});
            updated.add(id);
        }

        // Players who leave the radius (or change worlds) have their remaining
        // relative offset cancelled so their camera is not left tilted.
        for (UUID id : new java.util.HashSet<>(previousOffsets.keySet())) {
            if (updated.contains(id)) continue;
            float[] previous = previousOffsets.remove(id);
            Player viewer = org.bukkit.Bukkit.getPlayer(id);
            if (viewer != null && viewer.isOnline()) {
                cameraShake.sendRelativeRotation(viewer, -previous[0], -previous[1]);
            }
        }
    }

    private void resetCameraShake(Map<UUID, float[]> previousOffsets) {
        for (Map.Entry<UUID, float[]> entry : previousOffsets.entrySet()) {
            Player viewer = org.bukkit.Bukkit.getPlayer(entry.getKey());
            if (viewer != null && viewer.isOnline()) {
                float[] previous = entry.getValue();
                cameraShake.sendRelativeRotation(viewer, -previous[0], -previous[1]);
            }
        }
        previousOffsets.clear();
    }

    private void restoreBlocks(Map<Block, BlockState> originalBlocks,
                               Map<Block, Material> temporaryMaterials) {
        for (Map.Entry<Block, BlockState> entry : originalBlocks.entrySet()) {
            Block block = entry.getKey();
            Material expectedTemporaryType = temporaryMaterials.get(block);
            // Do not overwrite a block that another plugin or player changed
            // while the temporary impact debris was present.
            if (expectedTemporaryType != null && block.getType() == expectedTemporaryType) {
                entry.getValue().update(true, false);
            }
        }
        originalBlocks.clear();
        temporaryMaterials.clear();
    }

    private void cleanup(List<Entity> entities) {
        for (Entity entity : entities) {
            if (entity.isValid()) entity.remove();
        }
    }
}
