package ru.rytiniu;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;

final class WorldEffectManager implements Listener {
    private static final int RADIUS = 10;
    private static final int MAX_PARTICLE_BLOCKS = 16;

    private static final Set<Material> LIGHT_SOURCES = EnumSet.of(
            Material.TORCH, Material.WALL_TORCH, Material.LANTERN, Material.SOUL_LANTERN,
            Material.CANDLE, Material.CAMPFIRE, Material.SEA_LANTERN, Material.GLOWSTONE,
            Material.SHROOMLIGHT, Material.JACK_O_LANTERN, Material.REDSTONE_LAMP,
            Material.LAVA, Material.LAVA_CAULDRON, Material.FIRE, Material.SOUL_FIRE
    );

    private final JavaPlugin plugin;
    private final Map<Location, BlockData> savedLightBlocks = new ConcurrentHashMap<>();

    WorldEffectManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void removeLightSources(Location center) {
        World world = center.getWorld();
        if (world == null) {
            throw new IllegalArgumentException("Light effect center must have a world");
        }
        int centerX = center.getBlockX();
        int centerY = center.getBlockY();
        int centerZ = center.getBlockZ();
        int minChunkX = (centerX - RADIUS) >> 4;
        int maxChunkX = (centerX + RADIUS) >> 4;
        int minChunkZ = (centerZ - RADIUS) >> 4;
        int maxChunkZ = (centerZ + RADIUS) >> 4;

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                int currentChunkX = chunkX;
                int currentChunkZ = chunkZ;
                Location taskLocation = new Location(world, chunkX * 16 + 8, centerY,
                        chunkZ * 16 + 8);
                plugin.getServer().getRegionScheduler().run(plugin, taskLocation, task -> {
                    if (!world.isChunkLoaded(currentChunkX, currentChunkZ)) return;
                    List<Location> locations = new ArrayList<>();
                    int animatedBlocks = 0;
                    int startX = Math.max(centerX - RADIUS, currentChunkX * 16);
                    int endX = Math.min(centerX + RADIUS, currentChunkX * 16 + 15);
                    int startZ = Math.max(centerZ - RADIUS, currentChunkZ * 16);
                    int endZ = Math.min(centerZ + RADIUS, currentChunkZ * 16 + 15);
                    int minY = Math.max(world.getMinHeight(), centerY - RADIUS);
                    int maxY = Math.min(world.getMaxHeight() - 1, centerY + RADIUS);
                    for (int x = startX; x <= endX; x++) {
                        for (int y = minY; y <= maxY; y++) {
                            for (int z = startZ; z <= endZ; z++) {
                                int dx = x - centerX;
                                int dy = y - centerY;
                                int dz = z - centerZ;
                                if (dx * dx + dy * dy + dz * dz > RADIUS * RADIUS) continue;

                                Material type = world.getBlockAt(x, y, z).getType();
                                if (!LIGHT_SOURCES.contains(type)) continue;
                                Block block = world.getBlockAt(x, y, z);
                                Location location = block.getLocation();
                                savedLightBlocks.putIfAbsent(location, block.getBlockData());
                                block.setType(Material.AIR);
                                locations.add(location);
                                if (animatedBlocks++ < MAX_PARTICLE_BLOCKS) {
                                    Location particleLocation = location.clone().add(0.5, 0.5, 0.5);
                                    world.spawnParticle(Particle.SMOKE, particleLocation,
                                            5, 0.1, 0.1, 0.1, 0.02);
                                    world.spawnParticle(Particle.ASH, particleLocation,
                                            3, 0.1, 0.1, 0.1, 0.02);
                                }
                            }
                        }
                    }
                    if (!locations.isEmpty()) {
                        plugin.getServer().getRegionScheduler().runDelayed(plugin, taskLocation,
                                delayed -> restore(locations), 100L);
                    }
                });
            }
        }
    }

    private void restore(List<Location> locations) {
        for (Location location : locations) {
            restoreAt(location);
        }
    }

    void restoreAll() {
        Map<Location, BlockData> snapshot = new HashMap<>(savedLightBlocks);
        for (Map.Entry<Location, BlockData> entry : snapshot.entrySet()) {
            Location location = entry.getKey();
            plugin.getServer().getRegionScheduler().run(plugin, location,
                    task -> restoreAt(location));
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        int chunkX = event.getChunk().getX();
        int chunkZ = event.getChunk().getZ();
        for (Location location : savedLightBlocks.keySet()) {
            if (location.getWorld() == event.getWorld()
                    && (location.getBlockX() >> 4) == chunkX
                    && (location.getBlockZ() >> 4) == chunkZ) {
                restoreAt(location);
            }
        }
    }

    private void restoreAt(Location location) {
        World world = location.getWorld();
        if (world == null || !world.isChunkLoaded(location.getBlockX() >> 4,
                location.getBlockZ() >> 4)) return;
        BlockData data = savedLightBlocks.remove(location);
        if (data == null) return;
        Block block = world.getBlockAt(location);
        if (block.getType().isAir()) block.setBlockData(data);
    }
}