package ru.rytiniu;

import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class FoliaEntityTasks {
    private FoliaEntityTasks() {}

    static void forNearbyEntities(Plugin plugin, World world, Location center,
                                  double xRadius, double yRadius, double zRadius,
                                  Consumer<Entity> action) {
        int minChunkX = ((int) Math.floor(center.getX() - xRadius)) >> 4;
        int maxChunkX = ((int) Math.floor(center.getX() + xRadius)) >> 4;
        int minChunkZ = ((int) Math.floor(center.getZ() - zRadius)) >> 4;
        int maxChunkZ = ((int) Math.floor(center.getZ() + zRadius)) >> 4;
        Set<UUID> scheduledEntities = ConcurrentHashMap.newKeySet();

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                double minX = Math.max(center.getX() - xRadius, chunkX * 16.0);
                double maxX = Math.min(center.getX() + xRadius, (chunkX + 1) * 16.0);
                double minZ = Math.max(center.getZ() - zRadius, chunkZ * 16.0);
                double maxZ = Math.min(center.getZ() + zRadius, (chunkZ + 1) * 16.0);
                if (minX >= maxX || minZ >= maxZ) continue;

                Location regionLocation = new Location(world, chunkX * 16 + 8,
                        center.getY(), chunkZ * 16 + 8);
                BoundingBox query = new BoundingBox(minX, center.getY() - yRadius,
                        minZ, maxX, center.getY() + yRadius, maxZ);
                Bukkit.getRegionScheduler().run(plugin, regionLocation, task -> {
                    for (Entity entity : world.getNearbyEntities(query)) {
                        if (!scheduledEntities.add(entity.getUniqueId())) continue;
                        entity.getScheduler().run(plugin, entityTask -> {
                            if (entity.isValid() && !entity.isDead()) action.accept(entity);
                        }, () -> {});
                    }
                });
            }
        }
    }
}
