package ru.rytiniu;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class NewYearManager implements Listener, TabExecutor {
    private static final ZoneId MOSCOW = ZoneId.of("Europe/Moscow");
    private static final String NO_PERMISSION = "§cУ вас нет прав.";
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private final RytiniuPlugin plugin;
    private final File playerDataFile;
    private final Object progressLock = new Object();
    private final Map<UUID, Long> lastClaims = new HashMap<>();
    private final Set<UUID> claimedToday = new HashSet<>();
    private final Map<UUID, PlayerPosition> playerPositions = new ConcurrentHashMap<>();
    private volatile NewYearSettings settings;
    private LocalDate progressDate;
    private long totalGifts;
    private int todayCount;
    private boolean boostedToday;
    private ScheduledTask progressTask;
    private ScheduledTask particleTask;
    private ItemDisplay giftChestDisplay;

    public NewYearManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.playerDataFile = new File(plugin.getDataFolder(), "playerdata.yml");
        loadPlayerData();
        this.settings = readSettings();
    }

    public void start() {
        progressTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> checkNewDay(),
                20L, 1200L);
        updateParticles();
        spawnGiftChest();
    }

    public void shutdown() {
        if (progressTask != null) progressTask.cancel();
        if (particleTask != null) particleTask.cancel();
        if (giftChestDisplay != null && giftChestDisplay.isValid()) giftChestDisplay.remove();
        savePlayerData();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!requireAdmin(sender)) return true;
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                plugin.reloadConfig();
                settings = readSettings();
                updateParticles();
                spawnGiftChest();
                send(sender, "§aКонфигурация новогоднего ивента перезагружена.");
            });
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("info")) { sendInfo(sender); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("stats")) {
            send(sender, "§eВсего подарков выдано: §a" + getTotalGifts());
            return true;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("tree") && args[1].equalsIgnoreCase("set")) {
            if (!requireAdmin(sender)) return true;
            if (!(sender instanceof Player player)) { sender.sendMessage("§cТолько из игры."); return true; }
            player.getScheduler().run(plugin, task -> setTree(player), () -> {});
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tree") && args[1].equalsIgnoreCase("remove")) {
            if (!requireAdmin(sender)) return true;
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                if (!plugin.getConfig().getBoolean("newyear.tree.set", false)) {
                    send(sender, "§cЁлка не установлена."); return;
                }
                plugin.getConfig().set("newyear.tree.set", false);
                plugin.saveConfigAsync();
                settings = readSettings();
                updateParticles();
                send(sender, "§aЁлка удалена. Блоки остались на месте.");
            });
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tree") && args[1].equalsIgnoreCase("radius")) {
            if (!requireAdmin(sender)) return true;
            int radius;
            try { radius = Integer.parseInt(args[2]); if (radius < 1 || radius > 50) { send(sender, "§c1-50."); return true; } }
            catch (NumberFormatException e) { send(sender, "§cЧисло."); return true; }
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                plugin.getConfig().set("newyear.tree.radius", radius);
                plugin.saveConfigAsync();
                settings = readSettings();
                updateParticles();
                send(sender, "§aРадиус: " + radius);
            });
            return true;
        }

        // --- giftblock set ---
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("giftblock") && args[2].equalsIgnoreCase("set")) {
            if (!requireAdmin(sender)) return true;
            if (!(sender instanceof Player player)) { sender.sendMessage("§cТолько из игры."); return true; }
            player.getScheduler().run(plugin, task -> setGiftBlock(player), () -> {});
            return true;
        }
        // --- giftblock clear ---
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("giftblock") && args[2].equalsIgnoreCase("clear")) {
            if (!requireAdmin(sender)) return true;
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                plugin.getConfig().set("newyear.tree.gift-block.set", false);
                plugin.saveConfigAsync();
                settings = readSettings();
                send(sender, "§aБлок-подарок сброшен.");
            });
            return true;
        }
        // --- giftblock exact ---
        if (args.length == 4 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("giftblock") && args[2].equalsIgnoreCase("exact")) {
            if (!requireAdmin(sender)) return true;
            boolean exact = args[3].equalsIgnoreCase("true");
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                plugin.getConfig().set("newyear.tree.gift-block.exact-only", exact);
                plugin.saveConfigAsync();
                settings = readSettings();
                send(sender, "§aРежим: " + (exact ? "только блок" : "зона"));
            });
            return true;
        }

        // --- giftchest set ---
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("giftchest") && args[2].equalsIgnoreCase("set")) {
            if (!requireAdmin(sender)) return true;
            if (!(sender instanceof Player player)) { sender.sendMessage("§cТолько из игры."); return true; }
            player.getScheduler().run(plugin, task -> setGiftChest(player), () -> {});
            return true;
        }
        // --- giftchest clear ---
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("giftchest") && args[2].equalsIgnoreCase("clear")) {
            if (!requireAdmin(sender)) return true;
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                plugin.getConfig().set("newyear.gift-chest.set", false);
                plugin.saveConfigAsync();
                settings = readSettings();
                if (giftChestDisplay != null && giftChestDisplay.isValid()) giftChestDisplay.remove();
                send(sender, "§aСундук-подарок сброшен.");
            });
            return true;
        }

        sender.sendMessage("§e/ny tree set|remove|radius <n>|giftblock set|clear|exact <true|false>|giftchest set|clear | reload | info | stats");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                 @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("tree", "reload", "info", "stats").stream()
                    .filter(o -> o.startsWith(prefix))
                    .filter(o -> o.equals("info") || o.equals("stats") || sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tree")
                && sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("set", "remove", "radius", "giftblock", "giftchest").stream()
                    .filter(o -> o.startsWith(prefix)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("radius")
                && sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            return List.of("1", "3", "5", "10", "15", "20");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && (args[1].equalsIgnoreCase("giftblock") || args[1].equalsIgnoreCase("giftchest"))
                && sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            return List.of("set", "clear", "exact");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("giftblock") && args[2].equalsIgnoreCase("exact")
                && sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            return List.of("true", "false");
        }
        return List.of();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().breakBlocks()
                || !isProtected(event.getBlock().getLocation(), current)) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage("§cНельзя ломать ёлку!");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().placeBlocks()
                || !isProtected(event.getBlock().getLocation(), current)) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage("§cНельзя ставить блоки рядом с ёлкой!");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().igniteFire()
                || !isProtected(event.getBlock().getLocation(), current)) return;
        event.setCancelled(true);
        Player igniter = event.getPlayer();
        if (igniter != null) igniter.getScheduler().run(plugin,
                task -> igniter.sendMessage("§cНельзя поджигать ёлку!"), () -> {});
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().pvp()
                || !(event.getEntity() instanceof Player victim)
                || !(event.getDamager() instanceof Player attacker)) return;
        PlayerPosition attackerPosition = playerPositions.get(attacker.getUniqueId());
        PlayerPosition victimPosition = playerPositions.get(victim.getUniqueId());
        if (attackerPosition == null || victimPosition == null || !isProtected(victimPosition, current)
                || !isProtected(attackerPosition, current)) return;
        event.setCancelled(true);
        victim.getScheduler().run(plugin, task -> victim.sendMessage("§cНельзя драться возле ёлки!"), () -> {});
        attacker.getScheduler().run(plugin, task -> attacker.sendMessage("§cНельзя драться возле ёлки!"), () -> {});
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreeClick(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null) return;
        NewYearSettings current = settings;
        if (!current.enabled() || !current.tree().set()) return;
        Block clicked = event.getClickedBlock();
        Location clickedLocation = clicked.getLocation();

        // Сундук-подарок
        if (current.giftChest().set()
                && clickedLocation.getBlockX() == current.giftChest().x()
                && clickedLocation.getBlockY() == current.giftChest().y()
                && clickedLocation.getBlockZ() == current.giftChest().z()) {
            if (event.getAction().isRightClick()) {
                event.setCancelled(true);
                Player player = event.getPlayer();
                player.getScheduler().run(plugin, task -> claimGift(player), () -> {});
            }
            return;
        }

        // Блок-подарок
        if (current.giftBlock().set()) {
            if (!isGiftBlock(clicked, clickedLocation, current)) {
                if (current.giftBlock().exactOnly()) {
                    event.setCancelled(true);
                    Player player = event.getPlayer();
                    player.getScheduler().run(plugin, task ->
                            player.sendMessage(LEGACY.deserialize(current.messages().wrongBlock())), () -> {});
                }
                return;
            }
        } else {
            if (!isTreeClick(clicked, clickedLocation, current)) return;
        }

        if (!current.protection().interact()) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cВзаимодействие с ёлкой отключено.");
            return;
        }
        if (event.getAction().isRightClick()) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            player.getScheduler().run(plugin, task -> claimGift(player), () -> {});
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        cachePosition(event.getPlayer(), event.getPlayer().getLocation());
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().pvp()) return;
        Location to = event.getTo();
        Location from = event.getFrom();
        if (to == null || (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()
                && from.getWorld() == to.getWorld())) return;
        cachePosition(event.getPlayer(), to);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        playerPositions.remove(event.getPlayer().getUniqueId());
    }

    private void setTree(Player player) {
        Location location = player.getLocation();
        World world = location.getWorld();
        TreePosition tree = new TreePosition(world.getName(), location.getBlockX(),
                location.getBlockY(), location.getBlockZ(), true);
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            plugin.getConfig().set("newyear.tree.world", tree.world());
            plugin.getConfig().set("newyear.tree.x", tree.x());
            plugin.getConfig().set("newyear.tree.y", tree.y());
            plugin.getConfig().set("newyear.tree.z", tree.z());
            plugin.getConfig().set("newyear.tree.set", true);
            plugin.saveConfigAsync();
            settings = readSettings();
            updateParticles();
            send(player, format(settings.messages().treeSet(), Map.of(
                    "x", String.valueOf(tree.x()), "y", String.valueOf(tree.y()), "z", String.valueOf(tree.z()))));
        });
    }

    private void setGiftBlock(Player player) {
        Block target = player.getTargetBlockExact(10);
        if (target == null) { player.sendMessage("§cНаведись на блок в радиусе 10."); return; }
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            plugin.getConfig().set("newyear.tree.gift-block.set", true);
            plugin.getConfig().set("newyear.tree.gift-block.world", target.getWorld().getName());
            plugin.getConfig().set("newyear.tree.gift-block.x", target.getX());
            plugin.getConfig().set("newyear.tree.gift-block.y", target.getY());
            plugin.getConfig().set("newyear.tree.gift-block.z", target.getZ());
            plugin.getConfig().set("newyear.tree.gift-block.material", target.getType().name());
            plugin.getConfig().set("newyear.tree.gift-block.exact-only", true);
            plugin.saveConfigAsync();
            settings = readSettings();
            send(player, "§aБлок-подарок: " + target.getType()
                    + " на " + target.getX() + ", " + target.getY() + ", " + target.getZ());
        });
    }

    private void setGiftChest(Player player) {
        Block target = player.getTargetBlockExact(10);
        if (target == null) { player.sendMessage("§cНаведись на блок в радиусе 10."); return; }
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            plugin.getConfig().set("newyear.gift-chest.set", true);
            plugin.getConfig().set("newyear.gift-chest.world", target.getWorld().getName());
            plugin.getConfig().set("newyear.gift-chest.x", target.getX());
            plugin.getConfig().set("newyear.gift-chest.y", target.getY());
            plugin.getConfig().set("newyear.gift-chest.z", target.getZ());
            plugin.saveConfigAsync();
            settings = readSettings();
            spawnGiftChest();
            send(player, "§aСундук-подарок: " + target.getX() + ", " + target.getY() + ", " + target.getZ());
        });
    }

   private void spawnGiftChest() {
    NewYearSettings current = settings;
    if (giftChestDisplay != null && giftChestDisplay.isValid()) giftChestDisplay.remove();
    if (!current.giftChest().set()) return;
    
    World world = Bukkit.getWorld(current.giftChest().world());
    if (world == null) return;
    
    Location loc = new Location(world, current.giftChest().x(),
            current.giftChest().y(), current.giftChest().z());

    // Оборачиваем в RegionScheduler — это исправит краш
    plugin.getServer().getRegionScheduler().run(plugin, loc, task -> {
        world.getChunkAt(loc).load();
        Block block = loc.getBlock();
        if (block.getType() != Material.CHEST) block.setType(Material.CHEST);
        
        giftChestDisplay = world.spawn(loc.clone().add(0.5, 1.2, 0.5), ItemDisplay.class, entity -> {
            entity.setItemStack(new ItemStack(Material.RED_DYE));
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setViewRange(16f);
            entity.setTransformation(new Transformation(
                    new Vector3f(0, 0, 0), new Quaternionf(),
                    new Vector3f(0.7f, 0.7f, 0.7f), new Quaternionf()));
        });
    });
}

    private void claimGift(Player player) {
        NewYearSettings current = settings;
        if (!current.enabled() || !current.tree().set()) return;
        boolean boostedForClaim;
        synchronized (progressLock) {
            LocalDate today = LocalDate.now(MOSCOW);
            rollDateIfNeeded(today, false);
            Long last = lastClaims.get(player.getUniqueId());
            if (last != null && java.time.Instant.ofEpochMilli(last).atZone(MOSCOW).toLocalDate().equals(today)) {
                player.sendMessage(current.messages().alreadyClaimed());
                return;
            }
            lastClaims.put(player.getUniqueId(), System.currentTimeMillis());
            if (claimedToday.add(player.getUniqueId())) todayCount = claimedToday.size();
            totalGifts++;
            boostedForClaim = boostedToday;
        }
        savePlayerData();
        List<Reward> rewards = boostedForClaim ? current.boostedRewards() : current.defaultRewards();
        for (Reward reward : rewards) {
            if (ThreadLocalRandom.current().nextInt(100) >= reward.chance()) continue;
            int amount = ThreadLocalRandom.current().nextInt(reward.amountMin(), reward.amountMax() + 1);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(reward.material(), amount));
            overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
        }
        player.sendMessage(current.messages().giftReceived());
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 12,
                0.5, 0.5, 0.5, 0.0);
    }

    private void checkNewDay() {
        boolean changed;
        synchronized (progressLock) { changed = rollDateIfNeeded(LocalDate.now(MOSCOW), true); }
        if (changed) savePlayerData();
    }

    private boolean rollDateIfNeeded(LocalDate today, boolean announce) {
        if (progressDate == null) progressDate = today;
        if (!progressDate.isBefore(today)) return false;
        int completedCount = todayCount;
        progressDate = today;
        claimedToday.clear();
        todayCount = 0;
        boostedToday = completedCount >= 5;
        if (announce && settings.enabled() && settings.tree().set()) {
            String quality = completedCount >= 5 ? "лучше" : "обычными";
            String message = format(settings.messages().progress(),
                    Map.of("count", String.valueOf(completedCount), "quality", quality));
            Bukkit.broadcast(LEGACY.deserialize(message));
        }
        return true;
    }

    private void updateParticles() {
        if (particleTask != null) { particleTask.cancel(); particleTask = null; }
        NewYearSettings current = settings;
        if (!current.enabled() || !current.tree().set() || !current.particles().enabled()) return;
        World world = Bukkit.getWorld(current.tree().world());
        if (world == null) { plugin.getLogger().warning("New Year tree world not found: " + current.tree().world()); return; }
        Location anchor = new Location(world, current.tree().x(), current.tree().y(), current.tree().z());
        particleTask = Bukkit.getRegionScheduler().runAtFixedRate(plugin, anchor, task -> {
            NewYearSettings live = settings;
            if (!live.enabled() || !live.tree().set() || !live.particles().enabled()
                    || !live.tree().world().equals(world.getName())) return;
            int count = live.particles().count();
            for (int i = 0; i < count; i++) {
                double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
                double distance = ThreadLocalRandom.current().nextDouble(live.particles().radius() + 0.01);
                double x = live.tree().x() + Math.cos(angle) * distance;
                double y = live.tree().y() + ThreadLocalRandom.current().nextDouble(1, 10);
                double z = live.tree().z() + Math.sin(angle) * distance;
                Location particleLocation = new Location(world, x, y, z);
                Particle particle = live.particles().type();
                Bukkit.getRegionScheduler().run(plugin, particleLocation,
                        particleTask -> world.spawnParticle(particle, particleLocation, 1, 0, 0, 0, 0));
            }
        }, 20L, 20L);
    }

    private boolean isGiftBlock(Block block, Location location, NewYearSettings current) {
        GiftBlock gift = current.giftBlock();
        if (!gift.set()) return false;
        if (!isTreeWorld(location, current.tree())) return false;
        if (gift.exactOnly()) {
            return location.getBlockX() == gift.x()
                    && location.getBlockY() == gift.y()
                    && location.getBlockZ() == gift.z()
                    && (gift.material() == Material.AIR || block.getType() == gift.material());
        }
        double dx = location.getX() - current.tree().x();
        double dy = location.getY() - current.tree().y();
        double dz = location.getZ() - current.tree().z();
        return dx * dx + dy * dy + dz * dz <= current.protection().radius() * current.protection().radius();
    }

    private boolean isTreeClick(Block block, Location location, NewYearSettings current) {
        if (!isTreeWorld(location, current.tree())) return false;
        if (block.getType().name().endsWith("_LEAVES") && isProtected(location, current)) return true;
        double dx = location.getX() - current.tree().x();
        double dy = location.getY() - (current.tree().y() + current.treeBuild().height());
        double dz = location.getZ() - current.tree().z();
        return dx * dx + dy * dy + dz * dz <= 1.0;
    }

    private boolean isProtected(Location location, NewYearSettings current) {
        return current.tree().set() && isTreeWorld(location, current.tree())
                && isProtected(location.getX(), location.getY(), location.getZ(), current.tree(),
                current.protection().radius());
    }

    private boolean isProtected(PlayerPosition position, NewYearSettings current) {
        return current.tree().set() && position.world().equals(current.tree().world())
                && isProtected(position.x(), position.y(), position.z(), current.tree(),
                current.protection().radius());
    }

    private boolean isProtected(double x, double y, double z, TreePosition tree, int radius) {
        double dx = x - tree.x(); double dy = y - tree.y(); double dz = z - tree.z();
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    private boolean isTreeWorld(Location location, TreePosition tree) {
        return location.getWorld() != null && location.getWorld().getName().equals(tree.world());
    }

    private void cachePosition(Player player, Location location) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().pvp() || !isTreeWorld(location, current.tree())) {
            playerPositions.remove(player.getUniqueId()); return;
        }
        double dx = location.getX() - current.tree().x();
        double dy = location.getY() - current.tree().y();
        double dz = location.getZ() - current.tree().z();
        if (dx * dx + dy * dy + dz * dz > 100.0 * 100.0) { playerPositions.remove(player.getUniqueId()); return; }
        playerPositions.put(player.getUniqueId(), new PlayerPosition(
                location.getWorld().getName(), location.getX(), location.getY(), location.getZ()));
    }

    private void sendInfo(CommandSender sender) {
        NewYearSettings current = settings;
        if (!current.tree().set()) { send(sender, current.messages().treeNotSet()); return; }
        int count;
        synchronized (progressLock) { count = todayCount; }
        TreePosition tree = current.tree();
        String giftInfo = current.giftBlock().set()
                ? "§7Блок-подарок: §f" + current.giftBlock().material()
                  + " §7на §f" + current.giftBlock().x() + ", " + current.giftBlock().y() + ", " + current.giftBlock().z()
                  + (current.giftBlock().exactOnly() ? " §7(только он)" : " §7(зона)")
                : "§7Блок-подарок: §fне задан (клик по листве/звезде)";
        String chestInfo = current.giftChest().set()
                ? "§7Сундук-подарок: §f" + current.giftChest().x() + ", " + current.giftChest().y() + ", " + current.giftChest().z()
                : "§7Сундук-подарок: §fне задан";
        send(sender, "§eСегодня ёлку нажали §a" + count + " §eигроков. Ёлка: §b"
                + tree.world() + " " + tree.x() + " " + tree.y() + " " + tree.z());
        send(sender, giftInfo);
        send(sender, chestInfo);
    }

    private long getTotalGifts() { synchronized (progressLock) { return totalGifts; } }

    private void loadPlayerData() {
        org.bukkit.configuration.file.YamlConfiguration yaml =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(playerDataFile);
        totalGifts = yaml.getLong("newyear.total-gifts", 0);
        String savedDate = yaml.getString("newyear.current-date", "");
        try {
            progressDate = savedDate.isBlank() ? LocalDate.now(MOSCOW) : LocalDate.parse(savedDate);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Invalid date in playerdata.yml; starting today's progress.");
            progressDate = LocalDate.now(MOSCOW);
        }
        for (String id : yaml.getConfigurationSection("newyear.last-claims") == null
                ? Set.<String>of() : yaml.getConfigurationSection("newyear.last-claims").getKeys(false)) {
            try { lastClaims.put(UUID.fromString(id), yaml.getLong("newyear.last-claims." + id)); }
            catch (IllegalArgumentException exception) { plugin.getLogger().warning("Ignoring invalid UUID in playerdata.yml: " + id); }
        }
        for (String id : yaml.getStringList("newyear.claimed-today")) {
            try { claimedToday.add(UUID.fromString(id)); }
            catch (IllegalArgumentException exception) { plugin.getLogger().warning("Ignoring invalid daily UUID in playerdata.yml: " + id); }
        }
        todayCount = claimedToday.size();
        if (progressDate.isBefore(LocalDate.now(MOSCOW))) {
            int yesterdayCount = todayCount;
            progressDate = LocalDate.now(MOSCOW);
            claimedToday.clear();
            todayCount = 0;
            boostedToday = yesterdayCount >= 5;
        } else {
            boostedToday = yaml.getBoolean("newyear.boosted-today", false);
        }
    }

    private void savePlayerData() {
        long gifts; LocalDate date; Set<String> claimsToday; Map<UUID, Long> claims; boolean boosted;
        synchronized (progressLock) {
            gifts = totalGifts; date = progressDate;
            claimsToday = claimedToday.stream().map(UUID::toString).collect(java.util.stream.Collectors.toUnmodifiableSet());
            claims = new HashMap<>(lastClaims); boosted = boostedToday;
        }
        org.bukkit.configuration.file.YamlConfiguration yaml =
                new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("newyear.total-gifts", gifts);
        yaml.set("newyear.current-date", date.toString());
        yaml.set("newyear.claimed-today", claimsToday);
        yaml.set("newyear.boosted-today", boosted);
        for (Map.Entry<UUID, Long> entry : claims.entrySet()) yaml.set("newyear.last-claims." + entry.getKey(), entry.getValue());
        plugin.getAsyncConfigSaver().saveYamlAsync(playerDataFile, yaml);
    }

    private NewYearSettings readSettings() {
        var config = plugin.getConfig();
        boolean enabled = config.getBoolean("newyear.enabled", true);
        TreePosition tree = new TreePosition(config.getString("newyear.tree.world", "world"),
                config.getInt("newyear.tree.x", 0), config.getInt("newyear.tree.y", 64),
                config.getInt("newyear.tree.z", 0), config.getBoolean("newyear.tree.set", false));
        int radius = Math.max(1, config.getInt("newyear.tree.radius", 5));
        Messages messages = new Messages(
                config.getString("newyear.messages.no-permission", NO_PERMISSION),
                config.getString("newyear.messages.gift-received", "§aВы получили подарок от Ёлки! Возвращайтесь завтра!"),
                config.getString("newyear.messages.already-claimed", "§cВы уже получали подарок сегодня. Возвращайтесь завтра!"),
                config.getString("newyear.messages.tree-set", "§aЁлка установлена на {x}, {y}, {z}!"),
                config.getString("newyear.messages.tree-not-set", "§cЁлка не установлена. /ny tree set."),
                config.getString("newyear.messages.progress", "§eЁлку нажали {count}. Завтра подарки {quality}!"),
                config.getString("newyear.messages.wrong-block", "§cКликни по звезде на макушке ёлки!"));
        ParticleSettings particles = new ParticleSettings(config.getBoolean("newyear.particles.enabled", true),
                particle(config.getString("newyear.particles.type", "SNOWFLAKE")),
                Math.max(0, Math.min(100, config.getInt("newyear.particles.count", 5))),
                Math.max(1, config.getInt("newyear.particles.radius", 3)));
        Protection protection = new Protection(config.getBoolean("newyear.protection.break-blocks", false),
                config.getBoolean("newyear.protection.place-blocks", false),
                config.getBoolean("newyear.protection.ignite-fire", false),
                config.getBoolean("newyear.protection.pvp", false),
                config.getBoolean("newyear.protection.interact", true), radius);
        TreeBuild treeBuild = new TreeBuild(Math.max(4, Math.min(20, config.getInt("newyear.tree-build.height", 10))),
                blockMaterial(config.getString("newyear.tree-build.trunk", "SPRUCE_LOG"), Material.SPRUCE_LOG),
                blockMaterial(config.getString("newyear.tree-build.leaves", "SPRUCE_LEAVES"), Material.SPRUCE_LEAVES),
                config.getStringList("newyear.tree-build.decorations").stream()
                        .map(value -> blockMaterial(value, Material.GLOWSTONE)).toList(),
                blockMaterial(config.getString("newyear.tree-build.star", "END_ROD"), Material.END_ROD));
        GiftBlock giftBlock = new GiftBlock(
                config.getBoolean("newyear.tree.gift-block.set", false),
                config.getString("newyear.tree.gift-block.world", "world"),
                config.getInt("newyear.tree.gift-block.x", 0),
                config.getInt("newyear.tree.gift-block.y", 0),
                config.getInt("newyear.tree.gift-block.z", 0),
                material(config.getString("newyear.tree.gift-block.material", "END_ROD"), Material.END_ROD),
                config.getBoolean("newyear.tree.gift-block.exact-only", true));
        GiftChest giftChest = new GiftChest(
                config.getBoolean("newyear.gift-chest.set", false),
                config.getString("newyear.gift-chest.world", "world"),
                config.getInt("newyear.gift-chest.x", 0),
                config.getInt("newyear.gift-chest.y", 0),
                config.getInt("newyear.gift-chest.z", 0));
        return new NewYearSettings(enabled, tree, protection, particles, treeBuild, giftBlock, giftChest, messages,
                readRewards("newyear.rewards.default"), readRewards("newyear.rewards.boosted"));
    }

    private List<Reward> readRewards(String path) {
        List<Reward> rewards = new ArrayList<>();
        for (Map<?, ?> raw : plugin.getConfig().getMapList(path)) {
            Object materialValue = raw.get("material");
            Material material = material(materialValue == null ? "" : materialValue.toString(), null);
            if (material == null || !material.isItem() || material.isAir()) {
                plugin.getLogger().warning("Ignoring invalid New Year reward material: " + materialValue);
                continue;
            }
            int min = number(raw.get("amount-min"), 1);
            int max = number(raw.get("amount-max"), min);
            int chance = number(raw.get("chance"), 100);
            if (min < 1 || max < min || max > 64 || chance < 0 || chance > 100) {
                plugin.getLogger().warning("Ignoring invalid New Year reward for " + material);
                continue;
            }
            rewards.add(new Reward(material, min, max, chance));
        }
        return List.copyOf(rewards);
    }

    private void send(CommandSender sender, String message) {
        if (sender instanceof Player player) player.getScheduler().run(plugin, task -> player.sendMessage(LEGACY.deserialize(message)), () -> {});
        else sender.sendMessage(LEGACY.deserialize(message));
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return true;
        send(sender, settings.messages().noPermission());
        return false;
    }

    private static String format(String input, Map<String, String> replacements) {
        String output = input;
        for (Map.Entry<String, String> entry : replacements.entrySet())
            output = output.replace("{" + entry.getKey() + "}", entry.getValue());
        return output;
    }

    private static Material material(String value, @Nullable Material fallback) {
        Material material = Material.matchMaterial(value);
        return material == null ? fallback : material;
    }

    private static Material blockMaterial(String value, Material fallback) {
        Material material = material(value, fallback);
        return material.isBlock() ? material : fallback;
    }

    private static int number(@Nullable Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        try { return value == null ? fallback : Integer.parseInt(value.toString()); }
        catch (NumberFormatException exception) { return fallback; }
    }

    private static Particle particle(String value) {
        return switch (value.toUpperCase(Locale.ROOT)) {
            case "CLOUD" -> Particle.CLOUD;
            case "HEART" -> Particle.HEART;
            case "FLAME" -> Particle.FLAME;
            case "END_ROD" -> Particle.END_ROD;
            case "SNOWFLAKE" -> Particle.SNOWFLAKE;
            default -> Particle.SNOWFLAKE;
        };
    }

    private record TreePosition(String world, int x, int y, int z, boolean set) {}
    private record PlayerPosition(String world, double x, double y, double z) {}
    private record Reward(Material material, int amountMin, int amountMax, int chance) {}
    private record Messages(String noPermission, String giftReceived, String alreadyClaimed, String treeSet,
                            String treeNotSet, String progress, String wrongBlock) {}
    private record ParticleSettings(boolean enabled, Particle type, int count, int radius) {}
    private record Protection(boolean breakBlocks, boolean placeBlocks, boolean igniteFire, boolean pvp,
                              boolean interact, int radius) {}
    private record TreeBuild(int height, Material trunk, Material leaves, List<Material> decorations,
                             Material star) {}
    private record GiftBlock(boolean set, String world, int x, int y, int z, Material material, boolean exactOnly) {}
    private record GiftChest(boolean set, String world, int x, int y, int z) {}
    private record NewYearSettings(boolean enabled, TreePosition tree, Protection protection,
                                   ParticleSettings particles, TreeBuild treeBuild, GiftBlock giftBlock,
                                   GiftChest giftChest, Messages messages,
                                   List<Reward> defaultRewards, List<Reward> boostedRewards) {}
}