package ru.rytiniu;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

final class UtilityItemListener implements Listener {
    private static final int MAX_ORE_MARKERS = 64;
    private static final Set<Material> CROPS = EnumSet.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART
    );
    private static final Set<Material> ORES = EnumSet.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE, Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE, Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE, Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE, Material.ANCIENT_DEBRIS
    );
    private final RytiniuPlugin plugin;

    UtilityItemListener(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        plugin.getErrorLogManager().runItemAction(event.getItem(), "utility_use",
                event.getPlayer(), () -> handleUse(event));
    }

    private void handleUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        var data = meta.getPersistentDataContainer();
        Player player = event.getPlayer();

        if (data.has(UtilityItems.PORTABLE_CRAFTER_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            player.openWorkbench(null, true);
        } else if (data.has(UtilityItems.SMITHING_CHART_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            player.openSmithingTable(null, true);
        } else if (data.has(UtilityItems.BREWING_KIT_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            player.openInventory(Bukkit.createInventory(player, InventoryType.BREWING));
        } else if (data.has(UtilityItems.GARDEN_SICKLE_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            harvestCrops(player, item);
        } else if (data.has(UtilityItems.MINER_SCANNER_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            scanOres(player);
        } else if (data.has(UtilityItems.EXPERIENCE_CRYSTAL_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            player.giveExpLevels(10);
            LocationSafety.consumeItem(player, item, event.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND);
            player.getWorld().playSound(player.getLocation(), "minecraft:entity.experience_orb.pickup", 1.0f, 0.8f);
        } else if (data.has(UtilityItems.WEATHER_VANE_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!plugin.getCooldownManager().tryUse(player, "weather_vane", 600)) return;
            World world = player.getWorld();
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> cycleWeather(world));
        } else if (data.has(UtilityItems.CAMP_MARKER_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            player.setBedSpawnLocation(player.getLocation(), true);
            LocationSafety.consumeItem(player, item, event.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND);
            player.sendMessage("§aТочка возрождения установлена здесь.");
        } else if (data.has(UtilityItems.NATURALIST_GUIDE_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            describeTarget(player);
        }
    }

    @EventHandler
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item)) return;
        Player player = event.getPlayer();
        ItemStack bait = findBait(player);
        if (bait == null) return;
        plugin.getErrorLogManager().runItemAction(bait, "fishing_bait",
                player, () -> handleFish(event, player, bait));
    }

    private void handleFish(PlayerFishEvent event, Player player, ItemStack bait) {
        ItemStack bonusFish = new ItemStack(randomFish());
        var leftovers = player.getInventory().addItem(bonusFish);
        leftovers.values().forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        ItemStack offHand = player.getInventory().getItemInOffHand();
        LocationSafety.consumeItem(player, bait, offHand != null && offHand.isSimilar(bait));
        player.sendMessage("§bПриманка сработала: поймана дополнительная рыба.");
    }

    private void harvestCrops(Player player, ItemStack tool) {
        if (!plugin.getCooldownManager().tryUse(player, "garden_sickle", 40)) return;
        Location center = player.getLocation().clone();
        World world = center.getWorld();
        if (world == null) return;
        int centerX = center.getBlockX();
        int centerY = center.getBlockY();
        int centerZ = center.getBlockZ();
        ItemStack toolSnapshot = tool.clone();
        ConcurrentLinkedQueue<ItemStack> drops = new ConcurrentLinkedQueue<>();
        AtomicInteger harvested = new AtomicInteger();

        scheduleChunkArea(world, centerX, centerY, centerZ, 4, area -> {
            for (int x = area.minX; x <= area.maxX; x++) {
                for (int y = Math.max(world.getMinHeight(), centerY - 1);
                     y <= Math.min(world.getMaxHeight() - 1, centerY + 1); y++) {
                    for (int z = area.minZ; z <= area.maxZ; z++) {
                        Block block = world.getBlockAt(x, y, z);
                        if (!CROPS.contains(block.getType())
                                || !(block.getBlockData() instanceof Ageable crop)
                                || crop.getAge() < crop.getMaximumAge()) continue;
                        for (ItemStack drop : block.getDrops(toolSnapshot.clone())) {
                            drops.add(drop.clone());
                        }
                        crop.setAge(0);
                        block.setBlockData(crop);
                        harvested.incrementAndGet();
                    }
                }
            }
        }, () -> player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) return;
            ItemStack drop;
            while ((drop = drops.poll()) != null) {
                player.getInventory().addItem(drop).values().forEach(leftover ->
                        player.getWorld().dropItemNaturally(player.getLocation(), leftover));
            }
            int count = harvested.get();
            player.sendMessage(count == 0
                    ? "§7Рядом нет созревших культур."
                    : "§aСобрано грядок: " + count);
        }, () -> dropItems(world, center, drops)));
    }

    private void scanOres(Player player) {
        if (!plugin.getCooldownManager().tryUse(player, "miner_scanner", 100)) return;
        Location center = player.getLocation().clone();
        World world = center.getWorld();
        if (world == null) return;
        int centerX = center.getBlockX();
        int centerY = center.getBlockY();
        int centerZ = center.getBlockZ();
        AtomicInteger found = new AtomicInteger();
        AtomicInteger marked = new AtomicInteger();

        scheduleChunkArea(world, centerX, centerY, centerZ, 8, area -> {
            for (int x = area.minX; x <= area.maxX; x++) {
                for (int y = Math.max(world.getMinHeight(), centerY - 8);
                     y <= Math.min(world.getMaxHeight() - 1, centerY + 8); y++) {
                    for (int z = area.minZ; z <= area.maxZ; z++) {
                        Block block = world.getBlockAt(x, y, z);
                        if (!ORES.contains(block.getType())) continue;
                        found.incrementAndGet();
                        if (marked.incrementAndGet() <= MAX_ORE_MARKERS) {
                            world.spawnParticle(Particle.END_ROD,
                                    block.getLocation().add(0.5, 0.5, 0.5),
                                    5, 0.12, 0.12, 0.12, 0.01);
                        }
                    }
                }
            }
        }, () -> player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) return;
            int count = found.get();
            player.sendMessage(count == 0
                    ? "§7Сканер не обнаружил руд."
                    : "§bОбнаружено рудных блоков: " + count);
        }, () -> {}));
    }

    private void scheduleChunkArea(World world, int centerX, int centerY, int centerZ,
                                   int radius, Consumer<ChunkArea> action, Runnable complete) {
        int minChunkX = (centerX - radius) >> 4;
        int maxChunkX = (centerX + radius) >> 4;
        int minChunkZ = (centerZ - radius) >> 4;
        int maxChunkZ = (centerZ + radius) >> 4;
        AtomicInteger pending = new AtomicInteger(
                (maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1));

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                int currentChunkX = chunkX;
                int currentChunkZ = chunkZ;
                int minX = Math.max(centerX - radius, chunkX * 16);
                int maxX = Math.min(centerX + radius, chunkX * 16 + 15);
                int minZ = Math.max(centerZ - radius, chunkZ * 16);
                int maxZ = Math.min(centerZ + radius, chunkZ * 16 + 15);
                Location taskLocation = new Location(world, chunkX * 16 + 8,
                        centerY, chunkZ * 16 + 8);
                plugin.getServer().getRegionScheduler().run(plugin, taskLocation, task -> {
                    if (world.isChunkLoaded(currentChunkX, currentChunkZ)) {
                        action.accept(new ChunkArea(minX, maxX, minZ, maxZ));
                    }
                    if (pending.decrementAndGet() == 0) complete.run();
                });
            }
        }
    }

    private void dropItems(World world, Location location,
                           ConcurrentLinkedQueue<ItemStack> drops) {
        if (drops.isEmpty()) return;
        plugin.getServer().getRegionScheduler().run(plugin, location, task -> {
            ItemStack drop;
            while ((drop = drops.poll()) != null) {
                world.dropItemNaturally(location, drop);
            }
        });
    }

    private record ChunkArea(int minX, int maxX, int minZ, int maxZ) {}

    private void cycleWeather(World world) {
        if (!world.hasStorm()) {
            world.setStorm(true);
            world.setThundering(false);
            world.setWeatherDuration(12_000);
        } else if (!world.isThundering()) {
            world.setThundering(true);
            world.setThunderDuration(12_000);
        } else {
            world.setThundering(false);
            world.setStorm(false);
            world.setWeatherDuration(12_000);
        }
    }

    private void describeTarget(Player player) {
        Entity target = player.getTargetEntity(8);
        if (target == null) {
            player.sendMessage("§cНаведись на существо в радиусе 8 блоков.");
            return;
        }
        target.getScheduler().run(plugin, task -> {
            String displayName = target.customName() == null ? target.getType().name()
                    : PlainTextComponentSerializer.plainText().serialize(target.customName());
            String message = target instanceof LivingEntity living
                    ? "§6Запись: §f" + displayName + " §7| §cЗдоровье: "
                    + String.format(java.util.Locale.ROOT, "%.1f", living.getHealth()) + " HP"
                    : "§6Запись: §f" + displayName;
            player.getScheduler().run(plugin, playerTask -> {
                if (player.isOnline()) player.sendMessage(message);
            }, () -> {});
        }, () -> {});
    }

    private ItemStack findBait(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || item.getType().isAir()) continue;
            ItemMeta meta = item.getItemMeta();
            if (meta != null && meta.getPersistentDataContainer().has(UtilityItems.FISHING_BAIT_KEY, PersistentDataType.BYTE)) return item;
        }
        return null;
    }

    private Material randomFish() {
        return switch (ThreadLocalRandom.current().nextInt(4)) {
            case 0 -> Material.COD;
            case 1 -> Material.SALMON;
            case 2 -> Material.TROPICAL_FISH;
            default -> Material.PUFFERFISH;
        };
    }
}
