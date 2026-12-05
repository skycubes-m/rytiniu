package ru.rytiniu;

import java.util.EnumSet;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.plugin.Plugin;
import java.util.function.Consumer;

final class LocationSafety {
    private static final Set<Material> DANGEROUS_BLOCKS = EnumSet.of(
            Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.CACTUS, Material.MAGMA_BLOCK, Material.POWDER_SNOW,
            Material.COBWEB, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE
    );

    private LocationSafety() {}

    static boolean isSafeStanding(Location feet) {
        World world = feet.getWorld();
        if (world == null) return false;

        Block feetBlock = world.getBlockAt(feet);
        Block headBlock = feetBlock.getRelative(BlockFace.UP);
        Block groundBlock = feetBlock.getRelative(BlockFace.DOWN);

        return isPassable(feetBlock) && isPassable(headBlock)
                && groundBlock.getType().isSolid()
                && !isDangerous(groundBlock)
                && world.getWorldBorder().isInside(feet);
    }

    static void isSafeStanding(Plugin plugin, Location feet, Consumer<Boolean> result) {
        if (feet.getWorld() == null) {
            result.accept(false);
            return;
        }
        org.bukkit.Bukkit.getRegionScheduler().run(plugin, feet,
                task -> result.accept(isSafeStanding(feet)));
    }

    static boolean isFreeSpace(Player player, Location feet) {
        World world = feet.getWorld();
        if (world == null || !world.getWorldBorder().isInside(feet)) return false;

        double verticalOffset = feet.getY() - player.getLocation().getY();
        BoundingBox box = player.getBoundingBox().clone().shift(0, verticalOffset, 0);
        if (box.getMinY() < world.getMinHeight() || box.getMaxY() > world.getMaxHeight()) return false;

        int minX = floor(box.getMinX());
        int maxX = floor(box.getMaxX() - 1.0E-7);
        int minY = floor(box.getMinY());
        int maxY = floor(box.getMaxY() - 1.0E-7);
        int minZ = floor(box.getMinZ());
        int maxZ = floor(box.getMaxZ() - 1.0E-7);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (!isPassable(block) || !block.isPassable()) return false;
                }
            }
        }
        return true;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static boolean isPassable(Block block) {
        Material material = block.getType();
        if (material.isAir()) return true;
        if (block.isLiquid()) return false;
        if (isDangerous(block)) return false;
        return !material.isSolid();
    }

    private static boolean isDangerous(Block block) {
        return DANGEROUS_BLOCKS.contains(block.getType());
    }

    static void consumeItem(Player player, ItemStack item, boolean isOffHand) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else if (isOffHand) {
            player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
        } else {
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        }
    }

    static boolean isLightSource(Material material) {
        return material == Material.TORCH || material == Material.WALL_TORCH
                || material == Material.LANTERN || material == Material.SOUL_LANTERN
                || material == Material.CANDLE || material == Material.CAMPFIRE
                || material == Material.SEA_LANTERN || material == Material.GLOWSTONE
                || material == Material.SHROOMLIGHT || material == Material.JACK_O_LANTERN
                || material == Material.REDSTONE_LAMP || material == Material.LAVA
                || material == Material.LAVA_CAULDRON || material == Material.FIRE
                || material == Material.SOUL_FIRE;
    }
}
