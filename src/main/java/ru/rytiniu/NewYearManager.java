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
import org.bukkit.block.data.type.Leaves;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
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
    }

    public void shutdown() {
        if (progressTask != null) progressTask.cancel();
        if (particleTask != null) particleTask.cancel();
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
                send(sender, "§aКонфигурация новогоднего ивента перезагружена.");
            });
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("info")) {
            sendInfo(sender);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("stats")) {
            send(sender, "§eВсего подарков выдано: §a" + getTotalGifts());
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("set")) {
            if (!requireAdmin(sender)) return true;
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cУстановить ёлку можно только из игры.");
                return true;
            }
            player.getScheduler().run(plugin, task -> setTree(player), () -> {});
            return true;
        }
        sender.sendMessage("§e/ny tree set | reload | info | stats");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                 @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("tree", "reload", "info", "stats").stream()
                    .filter(option -> option.startsWith(prefix))
                    .filter(option -> option.equals("info") || option.equals("stats")
                            || sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tree")
                && sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            return "set".startsWith(args[1].toLowerCase(Locale.ROOT)) ? List.of("set") : List.of();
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
        if (igniter != null) {
            igniter.getScheduler().run(plugin,
                    task -> igniter.sendMessage("§cНельзя поджигать ёлку!"), () -> {});
        }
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
        victim.getScheduler().run(plugin,
                task -> victim.sendMessage("§cНельзя драться возле ёлки!"), () -> {});
        attacker.getScheduler().run(plugin,
                task -> attacker.sendMessage("§cНельзя драться возле ёлки!"), () -> {});
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTreeClick(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null) return;
        NewYearSettings current = settings;
        if (!current.enabled() || !current.tree().set()) return;
        Block clicked = event.getClickedBlock();
        Location clickedLocation = clicked.getLocation();
        if (!isTreeClick(clicked, clickedLocation, current)) return;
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
        NewYearSettings current = settings;
        Location location = player.getLocation();
        World world = location.getWorld();
        TreePosition tree = new TreePosition(world.getName(), location.getBlockX(),
                location.getBlockY(), location.getBlockZ(), true);
        buildTree(world, tree, current.treeBuild());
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

    private void buildTree(World world, TreePosition tree, TreeBuild build) {
        Material trunk = build.trunk();
        Material leaves = build.leaves();
        List<Material> decorations = build.decorations().stream()
                .toList();
        Material star = build.star();
        int height = build.height();
        for (int level = 0; level < height; level++) {
            int y = tree.y() + level;
            scheduleBlock(world, tree.x(), y, tree.z(), trunk);
            if (level > 0) {
                int radius = Math.max(0, (height - level) / 2);
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) > radius) continue;
                        if (dx == 0 && dz == 0) continue;
                        scheduleBlock(world, tree.x() + dx, y, tree.z() + dz, leaves);
                    }
                }
            }
        }
        int[] decorationLevels = {3, 5, 7};
        for (int i = 0; i < decorationLevels.length; i++) {
            int level = decorationLevels[i];
            if (level >= height || decorations.isEmpty()) continue;
            int radius = Math.max(1, (height - level) / 2);
            scheduleBlock(world, tree.x() + radius, tree.y() + level, tree.z(), decorations.get(i % decorations.size()));
            scheduleBlock(world, tree.x() - radius, tree.y() + level, tree.z(), decorations.get(i % decorations.size()));
            scheduleBlock(world, tree.x(), tree.y() + level, tree.z() + radius, decorations.get(i % decorations.size()));
            scheduleBlock(world, tree.x(), tree.y() + level, tree.z() - radius, decorations.get(i % decorations.size()));
        }
        scheduleBlock(world, tree.x(), tree.y() + height, tree.z(), star);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
                scheduleBlock(world, tree.x() + dx, tree.y(), tree.z() + dz, Material.SNOW_BLOCK);
            }
        }
    }

    private void scheduleBlock(World world, int x, int y, int z, Material material) {
        Location target = new Location(world, x, y, z);
        Bukkit.getRegionScheduler().run(plugin, target, task -> {
            if (y < world.getMinHeight() || y >= world.getMaxHeight()) return;
            Block block = world.getBlockAt(x, y, z);
            if (block.isEmpty() || block.isPassable() || block.getBlockData() instanceof Leaves) {
                block.setType(material, false);
            }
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
        synchronized (progressLock) {
            changed = rollDateIfNeeded(LocalDate.now(MOSCOW), true);
        }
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
        if (particleTask != null) {
            particleTask.cancel();
            particleTask = null;
        }
        NewYearSettings current = settings;
        if (!current.enabled() || !current.tree().set() || !current.particles().enabled()) return;
        World world = Bukkit.getWorld(current.tree().world());
        if (world == null) {
            plugin.getLogger().warning("New Year tree world not found: " + current.tree().world());
            return;
        }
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
        double dx = x - tree.x();
        double dy = y - tree.y();
        double dz = z - tree.z();
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    private boolean isTreeWorld(Location location, TreePosition tree) {
        return location.getWorld() != null && location.getWorld().getName().equals(tree.world());
    }

    private void cachePosition(Player player, Location location) {
        NewYearSettings current = settings;
        if (!current.enabled() || current.protection().pvp()
                || !isTreeWorld(location, current.tree())) {
            playerPositions.remove(player.getUniqueId());
            return;
        }
        double dx = location.getX() - current.tree().x();
        double dy = location.getY() - current.tree().y();
        double dz = location.getZ() - current.tree().z();
        if (dx * dx + dy * dy + dz * dz > 100.0 * 100.0) {
            playerPositions.remove(player.getUniqueId());
            return;
        }
        playerPositions.put(player.getUniqueId(), new PlayerPosition(
                location.getWorld().getName(), location.getX(), location.getY(), location.getZ()));
    }

    private void sendInfo(CommandSender sender) {
        NewYearSettings current = settings;
        if (!current.tree().set()) {
            send(sender, current.messages().treeNotSet());
            return;
        }
        int count;
        synchronized (progressLock) {
            count = todayCount;
        }
        TreePosition tree = current.tree();
        send(sender, "§eСегодня ёлку нажали §a" + count + " §eигроков. Ёлка: §b"
                + tree.world() + " " + tree.x() + " " + tree.y() + " " + tree.z());
    }

    private long getTotalGifts() {
        synchronized (progressLock) {
            return totalGifts;
        }
    }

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
            try {
                lastClaims.put(UUID.fromString(id), yaml.getLong("newyear.last-claims." + id));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring invalid UUID in playerdata.yml: " + id);
            }
        }
        for (String id : yaml.getStringList("newyear.claimed-today")) {
            try {
                claimedToday.add(UUID.fromString(id));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring invalid daily UUID in playerdata.yml: " + id);
            }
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
        long gifts;
        LocalDate date;
        Set<String> claimsToday;
        Map<UUID, Long> claims;
        boolean boosted;
        synchronized (progressLock) {
            gifts = totalGifts;
            date = progressDate;
            claimsToday = claimedToday.stream().map(UUID::toString)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            claims = new HashMap<>(lastClaims);
            boosted = boostedToday;
        }
        org.bukkit.configuration.file.YamlConfiguration yaml =
                new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("newyear.total-gifts", gifts);
        yaml.set("newyear.current-date", date.toString());
        yaml.set("newyear.claimed-today", claimsToday);
        yaml.set("newyear.boosted-today", boosted);
        for (Map.Entry<UUID, Long> entry : claims.entrySet()) {
            yaml.set("newyear.last-claims." + entry.getKey(), entry.getValue());
        }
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
                config.getString("newyear.messages.tree-set", "§aЁлка успешно установлена на координатах {x}, {y}, {z}!"),
                config.getString("newyear.messages.tree-not-set", "§cЁлка не установлена. Используйте /ny tree set."),
                config.getString("newyear.messages.progress",
                        "§eСегодня ёлку нажали {count} игроков! Завтра подарки будут {quality}!"));
        ParticleSettings particles = new ParticleSettings(config.getBoolean("newyear.particles.enabled", true),
                particle(config.getString("newyear.particles.type", "SNOWFLAKE")),
                Math.max(0, Math.min(100, config.getInt("newyear.particles.count", 5))),
                Math.max(1, config.getInt("newyear.particles.radius", 3)));
        Protection protection = new Protection(config.getBoolean("newyear.protection.break-blocks", false),
                config.getBoolean("newyear.protection.place-blocks", false),
                config.getBoolean("newyear.protection.ignite-fire", false),
                config.getBoolean("newyear.protection.pvp", false),
                config.getBoolean("newyear.protection.interact", true), radius);
        TreeBuild treeBuild = new TreeBuild(Math.max(4, Math.min(20,
                config.getInt("newyear.tree-build.height", 10))),
                blockMaterial(config.getString("newyear.tree-build.trunk", "SPRUCE_LOG"), Material.SPRUCE_LOG),
                blockMaterial(config.getString("newyear.tree-build.leaves", "SPRUCE_LEAVES"), Material.SPRUCE_LEAVES),
                config.getStringList("newyear.tree-build.decorations").stream()
                        .map(value -> blockMaterial(value, Material.GLOWSTONE)).toList(),
                blockMaterial(config.getString("newyear.tree-build.star", "END_ROD"), Material.END_ROD));
        return new NewYearSettings(enabled, tree, protection, particles, treeBuild, messages,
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
        if (sender instanceof Player player) {
            player.getScheduler().run(plugin, task -> player.sendMessage(LEGACY.deserialize(message)), () -> {});
        } else {
            sender.sendMessage(LEGACY.deserialize(message));
        }
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return true;
        send(sender, settings.messages().noPermission());
        return false;
    }

    private static String format(String input, Map<String, String> replacements) {
        String output = input;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            output = output.replace("{" + entry.getKey() + "}", entry.getValue());
        }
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
        try {
            return value == null ? fallback : Integer.parseInt(value.toString());
        } catch (NumberFormatException exception) {
            return fallback;
        }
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
                            String treeNotSet, String progress) {}
    private record ParticleSettings(boolean enabled, Particle type, int count, int radius) {}
    private record Protection(boolean breakBlocks, boolean placeBlocks, boolean igniteFire, boolean pvp,
                              boolean interact, int radius) {}
    private record TreeBuild(int height, Material trunk, Material leaves, List<Material> decorations,
                             Material star) {}
    private record NewYearSettings(boolean enabled, TreePosition tree, Protection protection,
                                   ParticleSettings particles, TreeBuild treeBuild, Messages messages,
                                   List<Reward> defaultRewards, List<Reward> boostedRewards) {}
}
