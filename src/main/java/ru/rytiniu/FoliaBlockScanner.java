package ru.rytiniu;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;

final class FoliaBlockScanner {
    private static final int BLOCKS_PER_TICK = 256;

    private FoliaBlockScanner() {}

    /** Старый API: квадрат по X/Z с ограничением Y. Делегирует в scanCube. */
    static void scanSquare(Plugin plugin, World world, int centerX, int centerY, int centerZ,
                           int radius, int minY, int maxY, Consumer<Block> action,
                           Runnable complete) {
        scanCube(plugin, world,
                centerX - radius, centerX + radius,
                minY, maxY,
                centerZ - radius, centerZ + radius,
                centerY, action, complete);
    }

    /**
     * Почанковое сканирование куба [minX..maxX] × [minY..maxY] × [minZ..maxZ].
     * Чтение — через {@link org.bukkit.ChunkSnapshot}, без создания Block-объектов на чтение.
     * Колбэк {@code action} получает {@link Block} только для реального применения изменений.
     */
    static void scanCube(Plugin plugin, World world,
                         int minX, int maxX, int minY, int maxY, int minZ, int maxZ,
                         int regionY,
                         Consumer<Block> action, Runnable complete) {
        int boundedMinY = Math.max(world.getMinHeight(), minY);
        int boundedMaxY = Math.min(world.getMaxHeight() - 1, maxY);
        if (boundedMinY > boundedMaxY || minX > maxX || minZ > maxZ) {
            complete.run();
            return;
        }

        int minChunkX = minX >> 4;
        int maxChunkX = maxX >> 4;
        int minChunkZ = minZ >> 4;
        int maxChunkZ = maxZ >> 4;
        AtomicInteger pending = new AtomicInteger(
                (maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1));

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                int currentChunkX = chunkX;
                int currentChunkZ = chunkZ;
                CubeScan scan = new CubeScan(world,
                        Math.max(minX, chunkX * 16),
                        Math.min(maxX, chunkX * 16 + 15),
                        Math.max(minZ, chunkZ * 16),
                        Math.min(maxZ, chunkZ * 16 + 15),
                        boundedMinY, boundedMaxY);
                Location taskLocation = new Location(world, chunkX * 16 + 8,
                        regionY, chunkZ * 16 + 8);
                Bukkit.getRegionScheduler().runAtFixedRate(plugin, taskLocation, task -> {
                    if (!world.isChunkLoaded(currentChunkX, currentChunkZ)) {
                        task.cancel();
                        finishChunk(pending, complete);
                        return;
                    }
                    scan.process(action);
                    if (scan.isFinished()) {
                        task.cancel();
                        finishChunk(pending, complete);
                    }
                }, 1L, 1L);
            }
        }
    }

    private static void finishChunk(AtomicInteger pending, Runnable complete) {
        if (pending.decrementAndGet() == 0) complete.run();
    }

    private static final class CubeScan {
        private final World world;
        private final int minX;
        private final int maxX;
        private final int minZ;
        private final int maxZ;
        private final int minY;
        private final int maxY;
        private final int depth;
        private final int height;
        private final int total;
        private int index;
        private org.bukkit.ChunkSnapshot snapshot;
        private int snapshotChunkX = Integer.MIN_VALUE;
        private int snapshotChunkZ = Integer.MIN_VALUE;

        private CubeScan(World world, int minX, int maxX, int minZ, int maxZ,
                         int minY, int maxY) {
            this.world = world;
            this.minX = minX;
            this.maxX = maxX;
            this.minZ = minZ;
            this.maxZ = maxZ;
            this.minY = minY;
            this.maxY = maxY;
            this.depth = maxZ - minZ + 1;
            this.height = maxY - minY + 1;
            this.total = (maxX - minX + 1) * depth * height;
        }

        private void process(Consumer<Block> action) {
            int limit = Math.min(total, index + BLOCKS_PER_TICK);
            while (index < limit) {
                int x = minX + index / (height * depth);
                int remainder = index % (height * depth);
                int y = minY + remainder / depth;
                int z = minZ + remainder % depth;
                // Snapshot нужен только для чтения; для записи всё равно берём Block.
                int chunkX = x >> 4;
                int chunkZ = z >> 4;
                if (snapshot == null || chunkX != snapshotChunkX || chunkZ != snapshotChunkZ) {
                    snapshot = world.getChunkAt(chunkX, chunkZ).getChunkSnapshot();
                    snapshotChunkX = chunkX;
                    snapshotChunkZ = chunkZ;
                }
                // Читаем тип из snapshot (быстро), но action получает Block —
                // он сам решает, менять ли блок (setType/setBlockData).
                // Если action только читает — Block будет создан лениво.
                org.bukkit.Material type = snapshot.getBlockType(x & 15, y, z & 15);
                if (type.isAir()) {
                    index++;
                    continue;
                }
                action.accept(world.getBlockAt(x, y, z));
                index++;
            }
        }

        private boolean isFinished() {
            return index >= total;
        }
    }
}