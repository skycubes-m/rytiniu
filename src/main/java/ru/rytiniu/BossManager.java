package ru.rytiniu;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.logging.Level;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.StructureSearchResult;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.EventPriority;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

public final class BossManager implements Listener {
    private static final int MAX_BOSS_DEFINITIONS = 100;
    private static final String DEFAULT_SPAWN_MESSAGE =
            "&c☠ {prefix}{boss} появился в мире {world} на координатах {x} {y} {z}!";
    private static final String DEFAULT_DEATH_MESSAGE =
            "&6Босс {prefix}{boss} побеждён игроком {killer}!";
    private static final double BOSS_ARENA_RADIUS = 50.0;
    public static final NamespacedKey BOSS_ID_KEY =
            new NamespacedKey("rytiniu", "boss_id");
    private static final NamespacedKey BOSS_ORIGIN_WORLD_KEY =
            new NamespacedKey("rytiniu", "boss_origin_world");
    private static final NamespacedKey BOSS_ORIGIN_X_KEY =
            new NamespacedKey("rytiniu", "boss_origin_x");
    private static final NamespacedKey BOSS_ORIGIN_Y_KEY =
            new NamespacedKey("rytiniu", "boss_origin_y");
    private static final NamespacedKey BOSS_ORIGIN_Z_KEY =
            new NamespacedKey("rytiniu", "boss_origin_z");
    private static final NamespacedKey BOSS_ARENA_MESSAGE_KEY =
            new NamespacedKey("rytiniu", "boss_arena_message");
    private static final NamespacedKey BOSS_PHASE_KEY =
            new NamespacedKey("rytiniu", "boss_phase");
    private static final NamespacedKey LOOT_CHANCE_KEY =
            new NamespacedKey("rytiniu", "boss_loot_chance");
    private static final NamespacedKey LOOT_GROUP_KEY =
            new NamespacedKey("rytiniu", "boss_loot_group");
    private static final NamespacedKey LOOT_GUARANTEED_KEY =
            new NamespacedKey("rytiniu", "boss_loot_guaranteed");
    private static final NamespacedKey ABILITY_USED_KEY =
            new NamespacedKey("rytiniu", "boss_ability_used");
    private static final NamespacedKey RAGE_SOUND_USED_KEY =
            new NamespacedKey("rytiniu", "boss_rage_sound_used");
    private static final NamespacedKey BOSS_OWNER_KEY =
            new NamespacedKey("rytiniu", "boss_owner");

    private final RytiniuPlugin plugin;
    private final Map<String, BossDefinition> bosses = new ConcurrentHashMap<>();
    private final Map<String, String> editing = new ConcurrentHashMap<>();
    private final Map<String, EquipmentSet> equipment = new ConcurrentHashMap<>();
    private final Map<String, Long> nextSpawnAt = new ConcurrentHashMap<>();
    private final Map<String, Integer> lastCountdownSeconds = new ConcurrentHashMap<>();
    private final Map<UUID, ChatEdit> chatEdits = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> selectedLootSlots = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lootEditSlots = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveBoss> activeBosses = new ConcurrentHashMap<>();
    private final Map<UUID, LivingEntity> orphanBosses = new ConcurrentHashMap<>();
    private final Map<String, Integer> activeCounts = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> activeCountsByOwner = new ConcurrentHashMap<>();
    private final Map<String, SpawnRequest> pendingAutoSpawns = new ConcurrentHashMap<>();
    private final Set<String> skipNextSpawn = ConcurrentHashMap.newKeySet();
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask spawnTask;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask reconcileInitTask;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask reconcileTask;
    private volatile boolean reconciling;
    private volatile long reconcileGeneration;

    public BossManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    public void start() {
        stop();
        beginReconcile(null);
        spawnTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin,
                task -> tickSpawns(), 100L, 20L);
    }

    public void stop() {
        if (spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
        }
        pendingAutoSpawns.values().forEach(SpawnRequest::cancel);
        pendingAutoSpawns.clear();
        if (reconcileTask != null) {
            reconcileTask.cancel();
            reconcileTask = null;
        }
        if (reconcileInitTask != null) {
            reconcileInitTask.cancel();
            reconcileInitTask = null;
        }
        reconcileGeneration++;
        reconciling = false;
    }

    public void reload() {
        pendingAutoSpawns.values().forEach(SpawnRequest::cancel);
        pendingAutoSpawns.clear();
        skipNextSpawn.clear();
        load();
        nextSpawnAt.clear();
        lastCountdownSeconds.clear();
        for (ActiveBoss active : activeBosses.values()) {
            if (bosses.containsKey(active.bossId())) continue;
            LivingEntity entity = active.entity();
            entity.getScheduler().run(plugin, task -> {
                if (entity.isValid()) entity.remove();
                unregisterActiveBoss(entity.getUniqueId());
            }, () -> unregisterActiveBoss(entity.getUniqueId()));
        }
    }

    public void reconcileNow(org.bukkit.command.CommandSender sender) {
        beginReconcile(sender);
    }

    public void listActive(org.bukkit.command.CommandSender sender) {
        listActive(sender, "all");
    }

    public void listActive(org.bukkit.command.CommandSender sender, String filter) {
        boolean includeTracked = filter.equals("all") || filter.equals("tracked");
        boolean includeReconciled = filter.equals("all") || filter.equals("reconciled");
        boolean includeOrphans = filter.equals("all") || filter.equals("orphan");
        List<ActiveBoss> active = activeBosses.values().stream()
                .filter(boss -> boss.reconciled() ? includeReconciled : includeTracked)
                .toList();
        long trackedCount = activeBosses.values().stream()
                .filter(boss -> !boss.reconciled()).count();
        long reconciledCount = activeBosses.values().stream()
                .filter(ActiveBoss::reconciled).count();
        sendToSender(sender, "§cБоссы: tracked=" + trackedCount
                + ", reconciled=" + reconciledCount + ", orphan=" + orphanBosses.size()
                + " | фильтр=" + filter);
        if (active.isEmpty() && (!includeOrphans || orphanBosses.isEmpty())) {
            sendToSender(sender, "§7Подходящих активных боссов нет.");
        }
        for (ActiveBoss boss : active) {
            boss.entity().getScheduler().run(plugin, task -> {
                if (!boss.entity().isValid()) return;
                Location location = boss.entity().getLocation();
                String state = boss.reconciled() ? "reconciled" : "tracked";
                sendToSender(sender, "§7- §f" + boss.bossId() + " §7[" + state + "] | "
                        + location.getWorld().getName() + " "
                        + location.getBlockX() + " " + location.getBlockY() + " "
                        + location.getBlockZ());
            }, () -> {});
        }
        if (!includeOrphans) return;
        for (LivingEntity orphan : orphanBosses.values()) {
            orphan.getScheduler().run(plugin, task -> {
                if (!orphan.isValid()) {
                    orphanBosses.remove(orphan.getUniqueId(), orphan);
                    return;
                }
                sendToSender(sender, "§c- orphan " + orphan.getUniqueId()
                        + " §7| " + orphan.getWorld().getName() + " "
                        + orphan.getLocation().getBlockX() + " "
                        + orphan.getLocation().getBlockY() + " "
                        + orphan.getLocation().getBlockZ());
            }, () -> orphanBosses.remove(orphan.getUniqueId(), orphan));
        }
    }

    public void showNextSpawn(org.bukkit.command.CommandSender sender, String id) {
        BossDefinition boss = bosses.get(id);
        if (boss == null) {
            sendToSender(sender, "§cБосс с ID «" + id + "» не найден.");
            return;
        }
        Long next = nextSpawnAt.get(id);
        if (pendingAutoSpawns.containsKey(id)) {
            sendToSender(sender, "§eДля босса «" + boss.name() + "» уже выполняется поиск точки спавна.");
            return;
        }
        long remainingSeconds = next == null
                ? boss.spawnIntervalTicks() / 20L
                : Math.max(0, (next - System.currentTimeMillis()) / 1000L);
        sendToSender(sender, "§eСледующий спавн «" + boss.name() + "»: через "
                + remainingSeconds + " сек."
                + (skipNextSpawn.contains(id) ? " (этот цикл пропущен)" : ""));
    }

    public boolean cancelPendingSpawn(org.bukkit.command.CommandSender sender, String id) {
        if (!bosses.containsKey(id)) return false;
        SpawnRequest request = pendingAutoSpawns.remove(id);
        if (request != null) {
            if (request.cancel()) {
                sendToSender(sender, "§eТекущий поиск точки спавна для «" + id + "» отменён.");
            } else {
                sendToSender(sender, "§eСпавн босса «" + id + "» уже начался.");
            }
        } else {
            skipNextSpawn.add(id);
            sendToSender(sender, "§eСледующий цикл спавна «" + id + "» будет пропущен.");
        }
        return true;
    }

    public boolean summon(Player player, String id) {
        BossDefinition boss = bosses.get(id);
        if (boss == null) return false;
        spawnBoss(player, boss, player.getLocation());
        return true;
    }

    public List<String> bossIds() {
        return bosses.keySet().stream().sorted().toList();
    }

    public boolean teleportToActiveBoss(Player player, String id) {
        ActiveBoss match = activeBosses.values().stream()
                .filter(active -> active.bossId().equalsIgnoreCase(id))
                .findFirst().orElse(null);
        if (match == null) return false;
        match.entity().getScheduler().run(plugin, task -> {
            if (!match.entity().isValid() || match.entity().isDead()) return;
            Location destination = match.entity().getLocation().clone().add(0, 1, 2);
            player.teleportAsync(destination).thenAccept(success ->
                    player.getScheduler().run(plugin, playerTask -> {
                        if (player.isOnline()) {
                            player.sendMessage(success ? "§aТелепорт к боссу выполнен."
                                    : "§cТелепорт к боссу отменён.");
                        }
                    }, null));
        }, () -> {});
        return true;
    }

    private void sendToSender(org.bukkit.command.CommandSender sender, String message) {
        if (sender instanceof Player player) {
            player.getScheduler().run(plugin, task -> player.sendMessage(message), () -> {});
        } else {
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> sender.sendMessage(message));
        }
    }

    public void open(Player player) {
        open(player, 0);
    }

    private void open(Player player, int requestedPage) {
        if (!requireAdmin(player)) return;
        int pageCount = Math.max(1, (bosses.size() + 25) / 26);
        int page = Math.max(0, Math.min(requestedPage, pageCount - 1));
        Inventory menu = Bukkit.createInventory(new BossMenuHolder(page), 54,
                Component.text("✦ Редактор боссов ✦", NamedTextColor.DARK_PURPLE));
        fill(menu);
        menu.setItem(10, bossAction(Material.ZOMBIE_HEAD, "Создать босса",
                "Создаёт босса на основе текущих настроек"));
        menu.setItem(12, bossAction(Material.SPAWNER, "Призвать выбранного босса",
                "Призывает босса в точке игрока"));
        menu.setItem(14, bossAction(Material.COMPASS, "Редактор позиций",
                "Сохранить точку и радиус случайного спавна"));
        menu.setItem(16, bossAction(Material.CHEST, "Редактор лута",
                "Положить предметы в ячейки и задать шансы"));
        menu.setItem(18, bossAction(Material.BARRIER, "Удалить выбранного босса",
                "Откроет подтверждение удаления"));
        menu.setItem(24, bossAction(Material.WRITABLE_BOOK, "Дублировать выбранного босса",
                "Создать копию выбранного босса и его настроек"));
        menu.setItem(25, bossAction(Material.COMMAND_BLOCK, "Команды боссов",
                "/skyb boss list | summon <id> | tp <id>"));
        menu.setItem(45, bossAction(Material.ARROW, "Предыдущая страница", "Список боссов"));
        menu.setItem(46, bossAction(Material.PAPER,
                "Страница " + (page + 1) + "/" + pageCount, "Боссов: " + bosses.size()));
        menu.setItem(47, bossAction(Material.ARROW, "Следующая страница", "Список боссов"));
        menu.setItem(49, back());

        List<BossDefinition> orderedBosses = bosses.values().stream()
                .sorted(java.util.Comparator.comparing(BossDefinition::id))
                .toList();
        int start = page * 26;
        int end = Math.min(start + 26, orderedBosses.size());
        int slot = 19;
        for (int index = start; index < end; index++) {
            menu.setItem(slot++, bossIcon(orderedBosses.get(index)));
        }
        player.openInventory(menu);
    }

    private boolean requireAdmin(Player player) {
        if (player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return true;
        player.sendMessage("§cНедостаточно прав.");
        player.closeInventory();
        return false;
    }

    private void fill(Inventory inventory) {
        ItemStack filler = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(" "));
            filler.setItemMeta(meta);
        }
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, filler.clone());
    }

    private ItemStack bossAction(Material material, String name, String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(name, NamedTextColor.LIGHT_PURPLE)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text(description, NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack back() {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text("← Назад", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack filler() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(" "));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack bossIcon(BossDefinition boss) {
        ItemStack item = new ItemStack(switch (boss.entityType()) {
            case WITHER -> Material.WITHER_SKELETON_SKULL;
            case BLAZE -> Material.BLAZE_POWDER;
            case SKELETON -> Material.SKELETON_SKULL;
            case ENDERMAN -> Material.ENDER_PEARL;
            default -> Material.ZOMBIE_HEAD;
        });
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(boss.name(), NamedTextColor.RED)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Тип: " + boss.entityType().name(), NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("HP: " + boss.health() + " | Броня: " + boss.armor(),
                            NamedTextColor.DARK_RED).decoration(TextDecoration.ITALIC, false),
                    Component.text("Интервал: " + formatTicks(boss.spawnIntervalTicks()),
                            NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                    Component.text("Радиус: " + boss.spawnRadius(),
                            NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                    Component.text(boss.enabled() ? "Статус: ВКЛ" : "Статус: ВЫКЛ",
                            boss.enabled() ? NamedTextColor.GREEN : NamedTextColor.RED)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("ЛКМ — выбрать | ПКМ — включить/выключить",
                            NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false)
            ));
            meta.getPersistentDataContainer().set(BOSS_ID_KEY,
                    PersistentDataType.STRING, boss.id());
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onBossMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BossMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!requireAdmin(player)) return;

        if (event.getRawSlot() == 49) {
            plugin.getAdminMenu().openMain(player);
            return;
        }
        if (event.getRawSlot() == 10) {
            createBoss(player);
            open(player);
            return;
        }
        if (event.getRawSlot() == 12) {
            String id = editing.get(player.getUniqueId().toString());
            if (id == null) {
                player.sendMessage("§cСначала выберите босса.");
                return;
            }
            BossDefinition boss = bosses.get(id);
            if (boss != null) spawnBoss(player, boss, player.getLocation());
            return;
        }
        if (event.getRawSlot() == 14) {
            openPositionEditor(player);
            return;
        }
        if (event.getRawSlot() == 16) {
            openLootEditor(player);
            return;
        }
        if (event.getRawSlot() == 18) {
            String id = editing.get(player.getUniqueId().toString());
            if (id == null || !bosses.containsKey(id)) {
                player.sendMessage("§cСначала выберите босса.");
                return;
            }
            openDeleteConfirmation(player, id);
            return;
        }
        if (event.getRawSlot() == 24) {
            String id = editing.get(player.getUniqueId().toString());
            if (id == null || !duplicateBoss(player, id)) {
                player.sendMessage("§cСначала выберите босса.");
            }
            return;
        }
        if (event.getRawSlot() == 45) {
            open(player, holder.page - 1);
            return;
        }
        if (event.getRawSlot() == 47) {
            open(player, holder.page + 1);
            return;
        }
        if (event.getRawSlot() == 25) {
            player.sendMessage("§e/skyb boss list");
            player.sendMessage("§e/skyb boss summon <id>");
            player.sendMessage("§e/skyb boss tp <id>");
            return;
        }

        ItemStack item = event.getCurrentItem();
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        String id = meta.getPersistentDataContainer().get(BOSS_ID_KEY,
                PersistentDataType.STRING);
        if (id == null) return;

        BossDefinition boss = bosses.get(id);
        if (boss == null) return;
        if (event.isRightClick()) {
            boss = boss.toBuilder().enabled(!boss.enabled()).build();
            bosses.put(id, boss);
            saveBoss(boss);
            open(player);
        } else {
            editing.put(player.getUniqueId().toString(), id);
            openSettings(player, boss);
        }
    }

    private void createBoss(Player player) {
        if (bosses.size() >= MAX_BOSS_DEFINITIONS) {
            player.sendMessage("§cДостигнут лимит боссов (" + MAX_BOSS_DEFINITIONS + ").");
            return;
        }
        int number = 1;
        while (bosses.containsKey("boss_" + number)) number++;
        String id = "boss_" + number;
        Location loc = player.getLocation();
        BossDefinition boss = new BossDefinition(id, "Новый Босс", EntityType.ZOMBIE,
                200.0, 8.0, 10.0, 20 * 60 * 5, 5, 64.0,
                loc.getWorld() == null ? player.getWorld().getName() : loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(), true,
                new ArrayList<>());
        bosses.put(id, boss);
        saveBoss(boss);
        plugin.getConfig().set("bosses." + id + ".prefix", "§c☠ ");
        plugin.getConfig().set("bosses." + id + ".messages.timer",
                "&eБосс {prefix}{boss} появится через {duration} в мире {world}!");
        plugin.getConfig().set("bosses." + id + ".messages.countdown",
                "&6☠ {prefix}{boss} появится через &c{seconds}&6 сек.!");
        plugin.getConfig().set("bosses." + id + ".messages.despawn",
                "&7Босс {prefix}{boss} исчез, не найдя достойного противника.");
        plugin.getConfig().set("bosses." + id + ".messages.leash",
                "&c✦ Арена отбрасывает {prefix}{boss} обратно! Радиус боя — {radius} блоков.");
        plugin.getConfig().set("bosses." + id + ".messages.phase2",
                "&6☠ {prefix}{boss} впадает в ярость! Его сила возросла.");
        plugin.getConfig().set("bosses." + id + ".messages.phase3",
                "&4☠ {prefix}{boss} пробуждает истинную мощь! Спасайтесь!");
        plugin.getConfig().set("bosses." + id + ".sounds.spawn", "ENTITY_WITHER_SPAWN");
        plugin.getConfig().set("bosses." + id + ".sounds.death", "ENTITY_WITHER_DEATH");
        plugin.getConfig().set("bosses." + id + ".sounds.rage", "ENTITY_RAVAGER_ROAR");
        plugin.getConfig().set("bosses." + id + ".loot-multiplier", 1.0);
        plugin.getConfig().set("bosses." + id + ".max-active-per-player", 2);
        plugin.getConfig().set("bosses." + id + ".ability.enabled", true);
        plugin.getConfig().set("bosses." + id + ".ability.type", "AURA");
        plugin.getConfig().set("bosses." + id + ".ability.threshold", 50);
        plugin.getConfig().set("bosses." + id + ".bossbar", true);
        plugin.getConfig().set("bosses." + id + ".biome", "ANY");
        plugin.getConfig().set("bosses." + id + ".structure", "ANY");
        plugin.getConfig().set("bosses." + id + ".time", "ANY");
        plugin.getConfig().set("bosses." + id + ".min-online", 0);
        plugin.getConfig().set("bosses." + id + ".max-online", 100);
        plugin.getConfig().set("bosses." + id + ".spawn-effect", "SPIRAL");
        plugin.getConfig().set("bosses." + id + ".death-effect", "BURST");
        plugin.saveConfig();
        editing.put(player.getUniqueId().toString(), id);
        player.sendMessage("§aСоздан босс «" + boss.name() + "».");
    }

    private boolean duplicateBoss(Player player, String sourceId) {
        BossDefinition source = bosses.get(sourceId);
        if (source == null) return false;
        if (bosses.size() >= MAX_BOSS_DEFINITIONS) {
            player.sendMessage("§cДостигнут лимит боссов (" + MAX_BOSS_DEFINITIONS + ").");
            return true;
        }
        int number = 1;
        while (bosses.containsKey("boss_" + number)) number++;
        String id = "boss_" + number;
        String copyName = source.name().length() > 40
                ? source.name().substring(0, 40) + " (копия)"
                : source.name() + " (копия)";
        BossDefinition copy = source.toBuilder().id(id).name(copyName).build();
        ConfigurationSection sourceConfig =
                plugin.getConfig().getConfigurationSection("bosses." + sourceId);
        if (sourceConfig != null) {
            for (String key : sourceConfig.getKeys(true)) {
                if (!sourceConfig.isConfigurationSection(key)) {
                    plugin.getConfig().set("bosses." + id + "." + key,
                            sourceConfig.get(key));
                }
            }
        }
        EquipmentSet sourceEquipment = equipment.get(sourceId);
        if (sourceEquipment != null) {
            equipment.put(id, new EquipmentSet(
                    sourceEquipment.helmet().clone(), sourceEquipment.chest().clone(),
                    sourceEquipment.legs().clone(), sourceEquipment.boots().clone(),
                    sourceEquipment.main().clone(), sourceEquipment.off().clone()));
        }
        bosses.put(id, copy);
        saveBoss(copy);
        editing.put(player.getUniqueId().toString(), id);
        player.sendMessage("§aСоздана копия босса «" + copy.name() + "».");
        open(player);
        return true;
    }

    private void deleteBoss(Player player, String id) {
        BossDefinition removed = bosses.remove(id);
        if (removed == null) {
            player.sendMessage("§cБосс уже удалён.");
            return;
        }
        plugin.getConfig().set("bosses." + id, null);
        plugin.saveConfig();
        equipment.remove(id);
        nextSpawnAt.remove(id);
        editing.entrySet().removeIf(entry -> entry.getValue().equals(id));
        plugin.getLogger().info("Boss " + id + " удалён игроком " + player.getName());

        for (ActiveBoss active : activeBosses.values()) {
            if (!active.bossId().equals(id)) continue;
            LivingEntity entity = active.entity();
            entity.getScheduler().run(plugin, task -> {
                if (entity.isValid()) entity.remove();
                unregisterActiveBoss(entity.getUniqueId());
            }, () -> unregisterActiveBoss(entity.getUniqueId()));
        }
        player.sendMessage("§aБосс «" + removed.name() + "» и его активные сущности удалены.");
        open(player);
    }

    private void openDeleteConfirmation(Player player, String id) {
        BossDefinition boss = bosses.get(id);
        if (boss == null) {
            player.sendMessage("§cБосс уже удалён.");
            return;
        }
        Inventory inventory = Bukkit.createInventory(new BossDeleteHolder(id), 27,
                Component.text("Подтвердить удаление?", NamedTextColor.DARK_RED));
        ItemStack details = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta detailsMeta = details.getItemMeta();
        if (detailsMeta != null) {
            detailsMeta.itemName(Component.text("Удаляемый босс: " + boss.name(),
                    NamedTextColor.RED));
            detailsMeta.lore(List.of(
                    Component.text("ID: " + boss.id(), NamedTextColor.GRAY),
                    Component.text("Здоровье: " + boss.health() + " HP", NamedTextColor.GRAY),
                    Component.text("Предметов в луте: " + boss.loot().size(), NamedTextColor.GRAY),
                    Component.text("Активных сущностей: "
                            + activeCounts.getOrDefault(id, 0), NamedTextColor.GRAY),
                    Component.text("Действие удалит настройки и активных боссов.",
                            NamedTextColor.RED)));
            details.setItemMeta(detailsMeta);
        }
        inventory.setItem(13, details);
        inventory.setItem(11, bossAction(Material.LIME_CONCRETE, "Да, удалить",
                "Удалить «" + boss.name() + "» и его активные сущности"));
        inventory.setItem(15, bossAction(Material.RED_CONCRETE, "Нет, отмена",
                "Вернуться к списку боссов"));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onBossDeleteConfirmClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BossDeleteHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !requireAdmin(player)) return;
        if (event.getRawSlot() == 11) {
            deleteBoss(player, holder.bossId);
        } else if (event.getRawSlot() == 15) {
            open(player);
        }
    }

    private void openSettings(Player player, BossDefinition boss) {
        Inventory menu = Bukkit.createInventory(new BossSettingsHolder(boss.id()), 54,
                Component.text("✦ Настройки босса ✦", NamedTextColor.RED));
        fill(menu);
        menu.setItem(10, bossAction(Material.HEART_OF_THE_SEA, "HP: " + boss.health(),
                "ЛКМ -100 | ПКМ +100"));
        menu.setItem(12, bossAction(Material.DIAMOND_SWORD, "Урон: " + boss.damage(),
                "ЛКМ -1 | ПКМ +1"));
        menu.setItem(14, bossAction(Material.NETHERITE_CHESTPLATE, "Броня: " + boss.armor(),
                "ЛКМ -1 | ПКМ +1"));
        menu.setItem(19, bossAction(Material.ZOMBIE_HEAD, "Тип: " + boss.entityType().name(),
                "Клик — следующий тип"));
        menu.setItem(21, bossAction(Material.CLOCK, "Интервал: " + formatTicks(boss.spawnIntervalTicks()),
                "ЛКМ -1 мин | ПКМ +1 мин"));
        menu.setItem(23, bossAction(Material.COMPASS, "Радиус: " + boss.spawnRadius(),
                "ЛКМ -8 | ПКМ +8"));
        menu.setItem(25, bossAction(Material.TOTEM_OF_UNDYING, "Макс. в мире: " + boss.maxActive(),
                "ЛКМ -1 | ПКМ +1"));
        menu.setItem(26, bossAction(Material.MOSSY_STONE_BRICKS,
                "Структура: " + getBossSetting(boss.id(), "structure", "ANY"),
                "Клик — следующая структура"));
        menu.setItem(28, bossAction(Material.LEATHER_HELMET, "Оборудование",
                "Предметы из рук и брони копируются через редактор лута"));
        menu.setItem(30, bossAction(Material.ENDER_PEARL, "Сохранить точку",
                "Центр случайного спавна = твоя позиция"));
        menu.setItem(32, bossAction(Material.CHEST, "Редактор лута",
                "До 36 предметов со шансом"));
        menu.setItem(34, bossAction(Material.REDSTONE, boss.enabled() ? "ВКЛ" : "ВЫКЛ",
                "Переключить боссов"));
        menu.setItem(16, bossAction(Material.NAME_TAG, "Имя: " + boss.name(),
                "Клик — ввести имя; поддерживаются {world}, {biome}, {time}"));
        menu.setItem(18, bossAction(Material.PAPER, "Префикс: " + getBossSetting(boss.id(),
                        "prefix", "§c☠ "),
                "Клик — ввести префикс в чат"));
        menu.setItem(37, bossAction(Material.BLAZE_POWDER,
                "Способность: " + getAbility(boss.id()).displayName(),
                "Клик — следующая | Shift+клик — вкл/выкл"));
        int lifetimeSeconds = getBossLifetimeSeconds(boss.id());
        menu.setItem(38, bossAction(Material.CLOCK,
                "Время жизни: " + (lifetimeSeconds == 0
                        ? "отключено" : formatDuration(lifetimeSeconds)),
                "Введи секунды в чат; 0 — не исчезает по таймеру"));
        menu.setItem(39, bossAction(Material.REDSTONE,
                "Триггер HP: " + getBossSetting(boss.id(), "ability.threshold", 50) + "%",
                "ЛКМ -10% | ПКМ +10%"));
        menu.setItem(41, bossAction(Material.MAP, "Мир: " + boss.world(),
                "Клик — следующий загруженный мир"));
        menu.setItem(43, bossAction(Material.OAK_SAPLING,
                "Биом: " + getBossSetting(boss.id(), "biome", "ANY"),
                "Клик — следующий фильтр"));
        menu.setItem(44, bossAction(Material.GOLD_INGOT,
                "Множитель лута: " + getBossSetting(boss.id(), "loot-multiplier", 1.0),
                "ЛКМ -0.25 | ПКМ +0.25"));
        menu.setItem(45, bossAction(Material.PLAYER_HEAD,
                "Макс. на игрока: " + getBossSetting(boss.id(),
                        "max-active-per-player", 2),
                "ЛКМ -1 | ПКМ +1"));
        menu.setItem(46, bossAction(Material.CLOCK,
                "Время: " + getBossSetting(boss.id(), "time", "ANY"),
                "Клик — любое/день/ночь"));
        menu.setItem(47, bossAction(Material.PLAYER_HEAD,
                "Мин. игроков: " + getBossSetting(boss.id(), "min-online", 0),
                "ЛКМ -1 | ПКМ +1"));
        menu.setItem(48, bossAction(Material.WRITABLE_BOOK, "Сообщения",
                "Настроить текст спавна/таймера/смерти через чат"));
        menu.setItem(50, bossAction(Material.BEACON,
                "BossBar: " + getBossSetting(boss.id(), "bossbar", true),
                "Клик — переключить"));
        menu.setItem(51, bossAction(Material.FIREWORK_ROCKET,
                "Эффект: " + getBossSetting(boss.id(), "spawn-effect", "SPIRAL"),
                "Клик — следующий эффект"));
        menu.setItem(52, bossAction(Material.FIREWORK_STAR,
                "Эффект смерти: " + getBossSetting(boss.id(), "death-effect", "BURST"),
                "Клик — следующий эффект"));
        menu.setItem(53, bossAction(Material.PLAYER_HEAD,
                "Макс. игроков: " + getBossSetting(boss.id(), "max-online", 100),
                "ЛКМ -1 | ПКМ +1"));
        menu.setItem(49, back());
        player.openInventory(menu);
    }

    private String getBossSetting(String id, String path, String fallback) {
        return plugin.getConfig().getString("bosses." + id + "." + path, fallback);
    }

    private int getBossSetting(String id, String path, int fallback) {
        return plugin.getConfig().getInt("bosses." + id + "." + path, fallback);
    }

    private boolean getBossSetting(String id, String path, boolean fallback) {
        return plugin.getConfig().getBoolean("bosses." + id + "." + path, fallback);
    }

    private double getBossSetting(String id, String path, double fallback) {
        return plugin.getConfig().getDouble("bosses." + id + "." + path, fallback);
    }

    private int getBossLifetimeSeconds(String id) {
        int globalFallback = Math.max(0, Math.min(86_400,
                plugin.getConfig().getInt("tracking.max_lifetime_seconds", 1_800)));
        return Math.max(0, Math.min(86_400,
                getBossSetting(id, "lifetime-seconds", globalFallback)));
    }

    public int getLifetimeSeconds(LivingEntity entity) {
        String id = entity.getPersistentDataContainer().get(BOSS_ID_KEY,
                PersistentDataType.STRING);
        if (id != null && bosses.containsKey(id)) return getBossLifetimeSeconds(id);
        return Math.max(0, Math.min(86_400,
                plugin.getConfig().getInt("tracking.max_lifetime_seconds", 1_800)));
    }

    private void setBossSetting(String id, String path, Object value) {
        plugin.getConfig().set("bosses." + id + "." + path, value);
        plugin.saveConfig();
    }

    private void beginChatEdit(Player player, String bossId, String field, String prompt) {
        chatEdits.put(player.getUniqueId(), new ChatEdit(bossId, field));
        player.closeInventory();
        player.sendMessage("§e" + prompt + " §7Напишите cancel для отмены.");
    }

    @EventHandler
    public void onChatEdit(AsyncChatEvent event) {
        ChatEdit edit = chatEdits.remove(event.getPlayer().getUniqueId());
        if (edit == null) return;
        event.setCancelled(true);
        String input = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Player player = event.getPlayer();
        player.getScheduler().run(plugin, task -> {
            if (!player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
                player.sendMessage("§cНедостаточно прав для изменения босса.");
                return;
            }
            if (input.equalsIgnoreCase("cancel")) {
                lootEditSlots.remove(player.getUniqueId());
                player.sendMessage("§7Изменение отменено.");
                return;
            }
            BossDefinition boss = bosses.get(edit.bossId());
            if (boss == null) {
                player.sendMessage("§cБосс уже не существует.");
                return;
            }
            switch (edit.field()) {
                case "name" -> {
                    if (input.isBlank() || input.length() > 48) {
                        player.sendMessage("§cИмя должно содержать от 1 до 48 символов.");
                        return;
                    }
                    boss = boss.toBuilder().name(input).build();
                    bosses.put(boss.id(), boss);
                    saveBoss(boss);
                }
                case "prefix" -> setBossSetting(boss.id(), "prefix",
                        input.length() > 24 ? input.substring(0, 24) : input);
                case "lifetime" -> {
                    int seconds;
                    try {
                        seconds = Integer.parseInt(input);
                    } catch (NumberFormatException exception) {
                        player.sendMessage("§cВведите целое число секунд от 0 до 86400.");
                        return;
                    }
                    if (seconds < 0 || seconds > 86_400) {
                        player.sendMessage("§cВремя жизни должно быть от 0 до 86400 секунд.");
                        return;
                    }
                    setBossSetting(boss.id(), "lifetime-seconds", seconds);
                }
                case "spawn-message", "death-message", "timer-message",
                     "countdown-message", "leash-message", "phase2-message",
                     "phase3-message", "despawn-message" -> {
                    if (input.length() > 512) {
                        player.sendMessage("§cСообщение слишком длинное (максимум 512 символов).");
                        return;
                    }
                    setBossSetting(boss.id(), "messages." + edit.field().replace("-message", ""),
                            input);
                }
                case "spawn-sound", "death-sound" -> {
                    Sound sound = getSound(input);
                    if (sound == null) {
                        player.sendMessage("§cНеизвестный звук Bukkit Sound.");
                        return;
                    }
                    setBossSetting(boss.id(),
                            "sounds." + edit.field().replace("-sound", ""),
                            Registry.SOUND_EVENT.getKey(sound).toString());
                }
                case "rage-sound" -> {
                    if (!input.isBlank() && getSound(input) == null) {
                        player.sendMessage("§cНеизвестный звук Bukkit Sound.");
                        return;
                    }
                    setBossSetting(boss.id(), "sounds.rage", input);
                }
                case "loot-name", "loot-lore" -> {
                    updateLootItemText(player, boss, edit.field(), input);
                    return;
                }
            }
            player.sendMessage("§aНастройка босса сохранена.");
            openSettings(player, bosses.get(edit.bossId()));
        }, null);
    }

    private void updateLootItemText(Player player, BossDefinition boss,
                                    String field, String input) {
        Integer menuSlot = lootEditSlots.remove(player.getUniqueId());
        int index = menuSlot == null ? -1 : lootIndexAtSlot(menuSlot);
        if (index < 0 || index >= boss.loot().size()) {
            player.sendMessage("§cНаграда больше не существует.");
            return;
        }
        if (input.length() > 256 || (field.equals("loot-name") && input.isBlank())) {
            player.sendMessage("§cИмя должно быть непустым, а текст — не длиннее 256 символов.");
            return;
        }
        List<LootEntry> updatedLoot = new ArrayList<>(boss.loot());
        LootEntry entry = updatedLoot.get(index);
        ItemStack item = entry.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        if (field.equals("loot-name")) {
            meta.displayName(Component.text(input));
        } else {
            List<Component> lore = meta.hasLore()
                    ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.text(input));
            meta.lore(lore);
        }
        item.setItemMeta(meta);
        updatedLoot.set(index, new LootEntry(item, entry.chance(),
                entry.group(), entry.guaranteed()));
        BossDefinition updated = boss.toBuilder().loot(updatedLoot).build();
        bosses.put(updated.id(), updated);
        saveBoss(updated);
        player.sendMessage("§aНаграда обновлена.");
        openLootEditor(player);
    }

    private int lootIndexAtSlot(int menuSlot) {
        int index = 0;
        for (int slot = 10; slot < 44; slot++) {
            if (!isLootSlot(slot)) continue;
            if (slot == menuSlot) return index;
            index++;
        }
        return -1;
    }

    private void openMessageEditor(Player player, String bossId) {
        Inventory menu = Bukkit.createInventory(new BossMessagesHolder(bossId), 45,
                Component.text("✦ Сообщения и звуки ✦", NamedTextColor.GOLD));
        fill(menu);
        menu.setItem(10, bossAction(Material.WRITABLE_BOOK, "Сообщение спавна",
                "Цвета через &: {boss}, {x}, {y}, {z}, {world}, {biome}, {time}"));
        menu.setItem(12, bossAction(Material.CLOCK, "Сообщение до спавна",
                "Цвета через &: {boss}, {seconds}, {duration}, {world}"));
        menu.setItem(14, bossAction(Material.REDSTONE_TORCH, "Обратный отсчёт",
                "Отправляется на секундах из boss-settings.countdown-seconds"));
        menu.setItem(16, bossAction(Material.BARRIER, "Возврат на арену",
                "Сообщение, когда босс отбрасывается за границу 50 блоков"));
        menu.setItem(19, bossAction(Material.BONE, "Сообщение смерти",
                "Цвета через &: {boss}, {killer}, {x}, {y}, {z}, {world}"));
        menu.setItem(21, bossAction(Material.BLAZE_POWDER, "Фаза ярости (66% HP)",
                "Сообщение при переходе во вторую фазу"));
        menu.setItem(23, bossAction(Material.WITHER_SKELETON_SKULL, "Истинная мощь (33% HP)",
                "Сообщение при переходе в третью фазу"));
        menu.setItem(25, bossAction(Material.CLOCK, "Сообщение исчезновения",
                "Цвета через &: {boss}, {x}, {y}, {z}, {world}"));
        menu.setItem(28, bossAction(Material.NOTE_BLOCK, "Звук спавна",
                "Введи Bukkit Sound key, например ENTITY_WITHER_SPAWN"));
        menu.setItem(30, bossAction(Material.NOTE_BLOCK, "Звук смерти",
                "Введи Bukkit Sound key, например ENTITY_WITHER_DEATH"));
        menu.setItem(32, bossAction(Material.NOTE_BLOCK, "Звук ярости",
                "Проигрывается один раз при 25% здоровья; пустой ввод отключает"));
        menu.setItem(40, back());
        player.openInventory(menu);
    }

    @EventHandler
    public void onBossMessagesClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BossMessagesHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!requireAdmin(player)) return;
        String field = switch (event.getRawSlot()) {
            case 10 -> "spawn-message";
            case 12 -> "timer-message";
            case 14 -> "countdown-message";
            case 16 -> "leash-message";
            case 19 -> "death-message";
            case 21 -> "phase2-message";
            case 23 -> "phase3-message";
            case 25 -> "despawn-message";
            case 28 -> "spawn-sound";
            case 30 -> "death-sound";
            case 32 -> "rage-sound";
            default -> null;
        };
        if (event.getRawSlot() == 40) {
            BossDefinition boss = bosses.get(holder.id);
            if (boss != null) openSettings(player, boss);
            return;
        }
        if (field == null) return;
        String prompt = field.endsWith("-sound")
                ? "Введите имя звука из Bukkit Sound"
                : "Введите сообщение в чат. Переменные будут подставлены автоматически.";
        beginChatEdit(player, holder.id, field, prompt);
    }

    @EventHandler
    public void onBossSettingsClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BossSettingsHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!requireAdmin(player)) return;
        if (event.getRawSlot() < 0
                || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        BossDefinition boss = bosses.get(holder.id);
        if (boss == null) return;

        switch (event.getRawSlot()) {
            case 10 -> boss = boss.toBuilder().health(Math.max(1, Math.min(1024,
                    boss.health() + (event.isRightClick() ? 100 : -100)))).build();
            case 12 -> boss = boss.toBuilder().damage(Math.max(0, Math.min(2048,
                    boss.damage() + (event.isRightClick() ? 1 : -1)))).build();
            case 14 -> boss = boss.toBuilder().armor(Math.max(0, Math.min(30,
                    boss.armor() + (event.isRightClick() ? 1 : -1)))).build();
            case 16 -> {
                beginChatEdit(player, holder.id, "name",
                        "Введите новое имя босса в чат (до 48 символов).");
                return;
            }
            case 18 -> {
                beginChatEdit(player, holder.id, "prefix",
                        "Введите префикс босса в чат (можно оставить пустым).");
                return;
            }
            case 19 -> boss = boss.toBuilder().entityType(nextEntityType(boss.entityType())).build();
            case 21 -> boss = boss.toBuilder().spawnIntervalTicks(Math.max(20,
                    Math.min(20 * 60 * 60 * 24, boss.spawnIntervalTicks()
                            + (event.isRightClick() ? 20 * 60 : -(20 * 60))))).build();
            case 23 -> boss = boss.toBuilder().spawnRadius(Math.max(8, Math.min(30_000,
                    boss.spawnRadius() + (event.isRightClick() ? 8 : -8)))).build();
            case 25 -> boss = boss.toBuilder().maxActive(Math.max(1, Math.min(100,
                    boss.maxActive() + (event.isRightClick() ? 1 : -1)))).build();
            case 26 -> setBossSetting(holder.id, "structure",
                    nextStructure(getBossSetting(holder.id, "structure", "ANY")));
            case 28 -> {
                equipment.put(holder.id, new EquipmentSet(
                        copyOrAir(player.getInventory().getHelmet()),
                        copyOrAir(player.getInventory().getChestplate()),
                        copyOrAir(player.getInventory().getLeggings()),
                        copyOrAir(player.getInventory().getBoots()),
                        copyOrAir(player.getInventory().getItemInMainHand()),
                        copyOrAir(player.getInventory().getItemInOffHand())));
                saveBoss(boss);
                player.sendMessage("§aЭкипировка босса скопирована с твоей.");
            }
            case 30 -> boss = boss.toBuilder().position(player.getLocation()).build();
            case 32 -> {
                saveBoss(boss);
                openLootEditor(player);
                return;
            }
            case 34 -> boss = boss.toBuilder().enabled(!boss.enabled()).build();
            case 37 -> {
                if (event.isShiftClick()) {
                    setBossSetting(holder.id, "ability.enabled",
                            !getBossSetting(holder.id, "ability.enabled", true));
                } else {
                    setBossSetting(holder.id, "ability.type",
                            nextAbility(getAbility(holder.id)).name());
                }
            }
            case 38 -> {
                beginChatEdit(player, holder.id, "lifetime",
                        "Введите время жизни босса в секундах от 0 до 86400 (0 — отключить).");
                return;
            }
            case 39 -> setBossSetting(holder.id, "ability.threshold",
                    Math.max(10, Math.min(90, getBossSetting(holder.id,
                            "ability.threshold", 50) + (event.isRightClick() ? 10 : -10))));
            case 41 -> {
                List<World> worlds = Bukkit.getWorlds();
                if (!worlds.isEmpty()) {
                    int current = 0;
                    for (int i = 0; i < worlds.size(); i++) {
                        if (worlds.get(i).getName().equals(boss.world())) current = i;
                    }
                    boss = boss.toBuilder()
                            .world(worlds.get((current + 1) % worlds.size()).getName()).build();
                }
            }
            case 43 -> setBossSetting(holder.id, "biome",
                    nextBiome(getBossSetting(holder.id, "biome", "ANY")));
            case 44 -> setBossSetting(holder.id, "loot-multiplier",
                    Math.max(0.25, Math.min(10.0, getBossSetting(holder.id,
                            "loot-multiplier", 1.0) + (event.isRightClick() ? 0.25 : -0.25))));
            case 45 -> setBossSetting(holder.id, "max-active-per-player",
                    Math.max(1, Math.min(100, getBossSetting(holder.id,
                            "max-active-per-player", 2) + (event.isRightClick() ? 1 : -1))));
            case 46 -> setBossSetting(holder.id, "time",
                    switch (getBossSetting(holder.id, "time", "ANY")) {
                        case "ANY" -> "DAY";
                        case "DAY" -> "NIGHT";
                        default -> "ANY";
                    });
            case 47 -> setBossSetting(holder.id, "min-online",
                    Math.max(0, Math.min(100, getBossSetting(holder.id,
                            "min-online", 0) + (event.isRightClick() ? 1 : -1))));
            case 48 -> {
                openMessageEditor(player, holder.id);
                return;
            }
            case 50 -> setBossSetting(holder.id, "bossbar",
                    !getBossSetting(holder.id, "bossbar", true));
            case 51 -> setBossSetting(holder.id, "spawn-effect",
                    nextEffect(getBossSetting(holder.id, "spawn-effect", "SPIRAL")));
            case 52 -> setBossSetting(holder.id, "death-effect",
                    nextEffect(getBossSetting(holder.id, "death-effect", "BURST")));
            case 53 -> setBossSetting(holder.id, "max-online",
                    Math.max(getBossSetting(holder.id, "min-online", 0), Math.min(100,
                            getBossSetting(holder.id, "max-online", 100)
                                    + (event.isRightClick() ? 1 : -1))));
            case 49 -> {
                open(player);
                return;
            }
        }
        bosses.put(holder.id, boss);
        saveBoss(boss);
        openSettings(player, boss);
    }

    private void openPositionEditor(Player player) {
        String id = editing.get(player.getUniqueId().toString());
        if (id == null) {
            player.sendMessage("§cСначала выберите босса.");
            return;
        }
        BossDefinition boss = bosses.get(id);
        if (boss == null) return;

        Inventory menu = Bukkit.createInventory(new PositionEditorHolder(id), 27,
                Component.text("✦ Редактор позиции босса ✦", NamedTextColor.AQUA));
        fill(menu);
        menu.setItem(10, bossAction(Material.ARROW, "← -8 X", "Сдвинуть центр"));
        menu.setItem(12, bossAction(Material.ARROW, "↑ -8 Z", "Сдвинуть центр"));
        menu.setItem(14, bossAction(Material.ARROW, "↓ +8 Z", "Сдвинуть центр"));
        menu.setItem(16, bossAction(Material.ARROW, "→ +8 X", "Сдвинуть центр"));
        menu.setItem(11, bossAction(Material.COMPASS, "Текущая позиция",
                "Центр: " + formatLocation(boss)));
        menu.setItem(13, bossAction(Material.ENDER_PEARL, "Телепорт к центру",
                "Показать позицию"));
        menu.setItem(15, bossAction(Material.REDSTONE_TORCH, "Сохранить",
                "Сохранить свою позицию как центр"));
        menu.setItem(22, back());
        player.openInventory(menu);
    }

    @EventHandler
    public void onPositionClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof PositionEditorHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!requireAdmin(player)) return;
        if (event.getRawSlot() < 0
                || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        BossDefinition boss = bosses.get(holder.id);
        if (boss == null) return;

        double x = boss.x();
        double z = boss.z();
        switch (event.getRawSlot()) {
            case 10 -> x -= 8;
            case 12 -> z -= 8;
            case 14 -> z += 8;
            case 16 -> x += 8;
            case 13 -> {
                Location target = new Location(player.getWorld(), x, boss.y(), z);
                player.teleportAsync(target);
                return;
            }
            case 15 -> boss = boss.toBuilder().position(player.getLocation()).build();
            case 22 -> {
                open(player);
                return;
            }
        }
        boss = boss.toBuilder().position(x, boss.y(), z).build();
        bosses.put(holder.id, boss);
        saveBoss(boss);
        openPositionEditor(player);
    }

    private void openLootEditor(Player player) {
        String id = editing.get(player.getUniqueId().toString());
        if (id == null) {
            player.sendMessage("§cСначала выберите босса.");
            return;
        }
        BossDefinition boss = bosses.get(id);
        if (boss == null) return;
        selectedLootSlots.remove(player.getUniqueId());

        Inventory menu = Bukkit.createInventory(new BossLootHolder(id), 54,
                Component.text("✦ Лут босса: " + boss.name() + " ✦", NamedTextColor.GOLD));
        for (int slot = 0; slot < menu.getSize(); slot++) {
            if (!isLootSlot(slot) && slot != 45 && slot != 49) {
                menu.setItem(slot, filler());
            }
        }
        int slot = 10;
        for (LootEntry entry : boss.loot()) {
            while (slot < 44 && !isLootSlot(slot)) slot++;
            if (slot >= 44) break;
            menu.setItem(slot++, lootIcon(entry));
        }
        menu.setItem(49, back());
        menu.setItem(45, bossAction(Material.CHEST, "Сохранить лут",
                "ЛКМ/ПКМ на предмет меняют шанс"));
        menu.setItem(46, bossAction(Material.NAME_TAG, "Имя и лор предмета",
                "Выбери награду, затем открой редактор"));
        menu.setItem(47, bossAction(Material.BOOK, "Предпросмотр лута",
                "Смоделировать 1000 открытий и показать ожидаемые награды"));
        player.openInventory(menu);
    }

    private void openLootItemEditor(Player player, BossLootHolder holder, int menuSlot) {
        int index = lootIndexAtSlot(menuSlot);
        BossDefinition boss = bosses.get(holder.id);
        if (boss == null || index < 0 || index >= boss.loot().size()) {
            player.sendMessage("§cСначала выберите предмет награды.");
            return;
        }
        Inventory menu = Bukkit.createInventory(
                new BossLootItemHolder(holder.id, menuSlot), 27,
                Component.text("Имя и описание награды", NamedTextColor.GOLD));
        fill(menu);
        menu.setItem(11, bossAction(Material.NAME_TAG, "Изменить имя",
                "Ввести новое имя предмета через чат"));
        menu.setItem(13, bossAction(Material.WRITABLE_BOOK, "Добавить строку лора",
                "Добавить одну строку описания через чат"));
        menu.setItem(15, bossAction(Material.BARRIER, "Очистить лор",
                "Удалить всё описание предмета"));
        menu.setItem(17, bossAction(Material.REDSTONE, "Удалить из лута",
                "Полностью убрать выбранный предмет из наград босса"));
        menu.setItem(22, back());
        player.openInventory(menu);
    }

    @EventHandler
    public void onLootItemEditorClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BossLootItemHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !requireAdmin(player)) return;
        switch (event.getRawSlot()) {
            case 11, 13 -> {
                lootEditSlots.put(player.getUniqueId(), holder.menuSlot);
                beginChatEdit(player, holder.bossId,
                        event.getRawSlot() == 11 ? "loot-name" : "loot-lore",
                        event.getRawSlot() == 11
                                ? "Введите новое имя награды (до 256 символов)."
                                : "Введите строку описания (до 256 символов).");
            }
            case 15 -> {
                BossDefinition boss = bosses.get(holder.bossId);
                int index = lootIndexAtSlot(holder.menuSlot);
                if (boss == null || index < 0 || index >= boss.loot().size()) return;
                List<LootEntry> updatedLoot = new ArrayList<>(boss.loot());
                LootEntry entry = updatedLoot.get(index);
                ItemStack item = entry.item().clone();
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.lore(null);
                    item.setItemMeta(meta);
                }
                updatedLoot.set(index, new LootEntry(item, entry.chance(),
                        entry.group(), entry.guaranteed()));
                BossDefinition updated = boss.toBuilder().loot(updatedLoot).build();
                bosses.put(updated.id(), updated);
                saveBoss(updated);
                openLootItemEditor(player, new BossLootHolder(holder.bossId), holder.menuSlot);
            }
            case 17 -> {
                BossDefinition boss = bosses.get(holder.bossId);
                int index = lootIndexAtSlot(holder.menuSlot);
                if (boss == null || index < 0 || index >= boss.loot().size()) {
                    player.sendMessage("§cНаграда больше не существует.");
                    return;
                }
                List<LootEntry> updatedLoot = new ArrayList<>(boss.loot());
                updatedLoot.remove(index);
                BossDefinition updated = boss.toBuilder().loot(updatedLoot).build();
                bosses.put(updated.id(), updated);
                saveBoss(updated);
                player.sendMessage("§aПредмет удалён из лута босса.");
                openLootEditor(player);
            }
            case 22 -> openLootEditor(player);
        }
    }

    @EventHandler
    public void onLootClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BossLootHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!requireAdmin(player)) {
            event.setCancelled(true);
            return;
        }

        int raw = event.getRawSlot();
        if (raw == 49) {
            event.setCancelled(true);
            saveLootEditor(player, holder.id, event.getView().getTopInventory());
            open(player);
            return;
        }
        if (raw == 45) {
            event.setCancelled(true);
            saveLootEditor(player, holder.id, event.getView().getTopInventory());
            player.sendMessage("§aЛут босса сохранён.");
            return;
        }
        if (raw == 46) {
            event.setCancelled(true);
            Integer selected = selectedLootSlots.get(player.getUniqueId());
            if (selected == null) {
                player.sendMessage("§cСначала выберите награду кликом.");
                return;
            }
            openLootItemEditor(player, holder, selected);
            return;
        }
        if (raw == 47) {
            event.setCancelled(true);
            previewLoot(player, holder.id);
            return;
        }
        if (raw >= event.getView().getTopInventory().getSize()) return;

        ItemStack current = event.getCurrentItem();
        if (isLootSlot(raw) && current != null
                && !current.getType().isAir() && current.getItemMeta() != null) {
            event.setCancelled(true);
            selectedLootSlots.put(player.getUniqueId(), raw);
            ItemStack copy = current.clone();
            ItemMeta meta = copy.getItemMeta();
            int chance = meta.getPersistentDataContainer()
                    .getOrDefault(LOOT_CHANCE_KEY, PersistentDataType.INTEGER, 100);
            String group = meta.getPersistentDataContainer()
                    .getOrDefault(LOOT_GROUP_KEY, PersistentDataType.STRING, "");
            boolean guaranteed = meta.getPersistentDataContainer()
                    .getOrDefault(LOOT_GUARANTEED_KEY, PersistentDataType.BYTE, (byte) 0) != 0;
            if (event.isShiftClick()) {
                group = nextLootGroup(group);
            } else if (event.getClick() == ClickType.MIDDLE) {
                guaranteed = !guaranteed;
            } else {
                chance += event.isLeftClick() ? 10 : -10;
                chance = Math.max(1, Math.min(100, chance));
            }
            meta.getPersistentDataContainer().set(LOOT_CHANCE_KEY,
                    PersistentDataType.INTEGER, chance);
            meta.getPersistentDataContainer().set(LOOT_GROUP_KEY,
                    PersistentDataType.STRING, group);
            meta.getPersistentDataContainer().set(LOOT_GUARANTEED_KEY,
                    PersistentDataType.BYTE, (byte) (guaranteed ? 1 : 0));
            List<Component> lore = meta.hasLore()
                    ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.removeIf(line -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(line).startsWith("Шанс выпадения:")
                    || net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(line).startsWith("ЛКМ/ПКМ")
                    || net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(line).startsWith("Группа:")
                    || net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(line).startsWith("Режим:"));
            lore.add(Component.text("Шанс выпадения: " + chance + "%",
                    NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("ЛКМ/ПКМ: +10/-10%",
                    NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Группа: " + (group.isEmpty() ? "нет" : group),
                    NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Режим: " + (guaranteed ? "гарантированный" : "случайный"),
                    guaranteed ? NamedTextColor.GREEN : NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            copy.setItemMeta(meta);
            event.getView().getTopInventory().setItem(raw, copy);
            return;
        }
        event.setCancelled(!isLootSlot(raw));
    }

    @EventHandler
    public void onLootClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof BossLootHolder holder)) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return;
        saveLootEditor(player, holder.id, event.getInventory());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        chatEdits.remove(playerId);
        selectedLootSlots.remove(playerId);
        lootEditSlots.remove(playerId);
        editing.remove(playerId.toString());
    }

    private ItemStack copyOrAir(ItemStack item) {
        return item == null || item.getType().isAir()
                ? new ItemStack(Material.AIR)
                : item.clone();
    }

    private ItemStack lootIcon(LootEntry entry) {
        ItemStack item = entry.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(LOOT_CHANCE_KEY,
                    PersistentDataType.INTEGER, entry.chance());
            meta.getPersistentDataContainer().set(LOOT_GROUP_KEY,
                    PersistentDataType.STRING, entry.group());
            meta.getPersistentDataContainer().set(LOOT_GUARANTEED_KEY,
                    PersistentDataType.BYTE, (byte) (entry.guaranteed() ? 1 : 0));
            List<Component> lore = meta.hasLore()
                    ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.text("Шанс выпадения: " + entry.chance() + "%",
                    NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Группа: " + (entry.group().isEmpty() ? "нет" : entry.group()),
                    NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Режим: " + (entry.guaranteed() ? "гарантированный" : "случайный"),
                    entry.guaranteed() ? NamedTextColor.GREEN : NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("ЛКМ/ПКМ: шанс | Shift+ПКМ: группа | колесо: режим",
                    NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isLootSlot(int slot) {
        return slot >= 10 && slot <= 16
                || slot >= 19 && slot <= 25
                || slot >= 28 && slot <= 34
                || slot >= 37 && slot <= 43;
    }

    private String nextLootGroup(String group) {
        return switch (group) {
            case "" -> "A";
            case "A" -> "B";
            case "B" -> "C";
            case "C" -> "D";
            case "D" -> "E";
            default -> "";
        };
    }

    private void saveLootEditor(Player player, String id, Inventory inventory) {
        BossDefinition boss = bosses.get(id);
        if (boss == null) return;
        if (!(inventory.getHolder() instanceof BossLootHolder)) return;

        List<LootEntry> loot = new ArrayList<>();
        for (int slot = 10; slot < 44; slot++) {
            if (!isLootSlot(slot)) continue;
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) continue;
            ItemMeta meta = item.getItemMeta();
            int chance = 100;
            String group = "";
            boolean guaranteed = false;
            if (meta != null) {
                chance = meta.getPersistentDataContainer()
                        .getOrDefault(LOOT_CHANCE_KEY, PersistentDataType.INTEGER, 100);
                group = meta.getPersistentDataContainer()
                        .getOrDefault(LOOT_GROUP_KEY, PersistentDataType.STRING, "");
                guaranteed = meta.getPersistentDataContainer()
                        .getOrDefault(LOOT_GUARANTEED_KEY, PersistentDataType.BYTE, (byte) 0) != 0;
            }
            chance = Math.max(1, Math.min(100, chance));
            ItemStack copy = item.clone();
            copy.setAmount(copy.getMaxStackSize() == 1 ? 1 : Math.min(copy.getAmount(), copy.getMaxStackSize()));
            ItemMeta copyMeta = copy.getItemMeta();
            if (copyMeta != null) {
                copyMeta.getPersistentDataContainer().remove(LOOT_CHANCE_KEY);
                copyMeta.getPersistentDataContainer().remove(LOOT_GROUP_KEY);
                copyMeta.getPersistentDataContainer().remove(LOOT_GUARANTEED_KEY);
                stripLootEditorLore(copyMeta);
                copy.setItemMeta(copyMeta);
            }
            loot.add(new LootEntry(copy, chance, group, guaranteed));
        }
        BossDefinition updated = boss.toBuilder().loot(loot).build();
        bosses.put(id, updated);
        saveBoss(updated);
    }

    private void stripLootEditorLore(ItemMeta meta) {
        if (!meta.hasLore()) return;
        List<Component> lore = new ArrayList<>(meta.lore());
        lore.removeIf(line -> {
            String plain = PlainTextComponentSerializer.plainText().serialize(line);
            return plain.startsWith("Шанс выпадения:")
                    || plain.startsWith("Группа:")
                    || plain.startsWith("Режим:")
                    || plain.startsWith("ЛКМ/ПКМ:");
        });
        meta.lore(lore.isEmpty() ? null : lore);
    }

    private void previewLoot(Player player, String bossId) {
        BossDefinition boss = bosses.get(bossId);
        if (boss == null) return;
        Map<String, Integer> simulatedTotals = new HashMap<>();
        double multiplier = getBossSetting(boss.id(), "loot-multiplier", 1.0);
        for (int attempt = 0; attempt < 1_000; attempt++) {
            for (LootEntry entry : BossLoot.roll(boss.loot(), ThreadLocalRandom.current())) {
                addPreviewAmount(simulatedTotals, entry.item(),
                        BossLoot.scaledAmount(entry.item(), multiplier, ThreadLocalRandom.current()));
            }
        }
        player.sendMessage("§6Предпросмотр лута (1000 симуляций), множитель "
                + getBossSetting(boss.id(), "loot-multiplier", 1.0) + ":");
        simulatedTotals.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(12)
                .forEach(entry -> player.sendMessage("§7- " + entry.getKey()
                        + ": §f" + String.format(Locale.ROOT, "%.2f",
                        entry.getValue() / 1000.0) + " шт./убийство"));
        if (simulatedTotals.isEmpty()) player.sendMessage("§7Наград нет.");
    }

    private void addPreviewAmount(Map<String, Integer> totals, ItemStack item, int amount) {
        if (amount <= 0) return;
        String display = item.hasItemMeta() && item.getItemMeta().hasDisplayName()
                ? PlainTextComponentSerializer.plainText()
                .serialize(item.getItemMeta().displayName()) : item.getType().name();
        totals.merge(display, amount, Integer::sum);
    }

    private void load() {
        bosses.clear();
        equipment.clear();
        nextSpawnAt.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("bosses");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            if (bosses.size() >= MAX_BOSS_DEFINITIONS) {
                plugin.getLogger().warning("Ignoring boss " + id + ": maximum of "
                        + MAX_BOSS_DEFINITIONS + " definitions reached.");
                continue;
            }
            String path = "bosses." + id;
            EntityType entityType = EntityType.ZOMBIE;
            try {
                EntityType configuredType = EntityType.valueOf(plugin.getConfig()
                        .getString(path + ".type", "ZOMBIE").toUpperCase(Locale.ROOT));
                if (isBossEntityType(configuredType)) {
                    entityType = configuredType;
                } else {
                    plugin.getLogger().warning("Boss " + id
                            + " has non-living entity type; using ZOMBIE.");
                }
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Boss " + id
                        + " has invalid entity type; using ZOMBIE.");
            }
            List<LootEntry> loot = new ArrayList<>();
            for (Map<?, ?> raw : plugin.getConfig().getMapList(path + ".loot")) {
                int chance = raw.get("chance") instanceof Number number
                        ? number.intValue() : 100;
                String group = raw.get("group") instanceof String value ? value : "";
                boolean guaranteed = raw.get("guaranteed") instanceof Boolean value && value;
                Object itemRaw = raw.get("item");
                if (itemRaw instanceof Map<?, ?> itemMap) {
                    try {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> serialized =
                                (Map<String, Object>) itemMap;
                        ItemStack item = ItemStack.deserialize(serialized);
                        loot.add(new LootEntry(item, Math.max(1, Math.min(100, chance)),
                                group, guaranteed));
                    } catch (Exception exception) {
                        plugin.getLogger().log(Level.WARNING,
                                "Skipping invalid loot item for boss " + id, exception);
                    }
                }
            }
            BossDefinition boss = new BossDefinition(
                    id,
                    plugin.getConfig().getString(path + ".name", "Босс"),
                    entityType,
                    bounded(plugin.getConfig().getDouble(path + ".health", 200), 200, 1, 1024),
                    bounded(plugin.getConfig().getDouble(path + ".damage", 8), 8, 0, 2048),
                    bounded(plugin.getConfig().getDouble(path + ".armor", 10), 10, 0, 30),
                    Math.max(20, Math.min(20 * 60 * 60 * 24,
                            plugin.getConfig().getInt(path + ".interval", 20 * 60 * 5))),
                    Math.max(1, Math.min(100,
                            plugin.getConfig().getInt(path + ".max_active", 5))),
                    bounded(plugin.getConfig().getDouble(path + ".radius", 64), 64, 8, 30_000),
                    plugin.getConfig().getString(path + ".world",
                            plugin.getServer().getWorlds().stream().findFirst()
                                    .map(World::getName).orElse("world")),
                    plugin.getConfig().getDouble(path + ".x", 0),
                    plugin.getConfig().getDouble(path + ".y", 64),
                    plugin.getConfig().getDouble(path + ".z", 0),
                    plugin.getConfig().getBoolean(path + ".enabled", true),
                    loot);
            bosses.put(id, boss);
            loadEquipment(id, path);
        }
    }

    private double bounded(double value, double fallback, double min, double max) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }

    private void saveBoss(BossDefinition boss) {
        String path = "bosses." + boss.id();
        plugin.getConfig().set(path + ".name", boss.name());
        plugin.getConfig().set(path + ".type", boss.entityType().name());
        plugin.getConfig().set(path + ".health", boss.health());
        plugin.getConfig().set(path + ".damage", boss.damage());
        plugin.getConfig().set(path + ".armor", boss.armor());
        plugin.getConfig().set(path + ".interval", boss.spawnIntervalTicks());
        plugin.getConfig().set(path + ".max_active", boss.maxActive());
        plugin.getConfig().set(path + ".radius", boss.spawnRadius());
        plugin.getConfig().set(path + ".world", boss.world());
        plugin.getConfig().set(path + ".x", boss.x());
        plugin.getConfig().set(path + ".y", boss.y());
        plugin.getConfig().set(path + ".z", boss.z());
        plugin.getConfig().set(path + ".enabled", boss.enabled());

        List<Map<String, Object>> loot = new ArrayList<>();
        for (LootEntry entry : boss.loot()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("chance", entry.chance());
            row.put("group", entry.group());
            row.put("guaranteed", entry.guaranteed());
            row.put("item", entry.item().serialize());
            loot.add(row);
        }
        plugin.getConfig().set(path + ".loot", loot);
        saveEquipment(boss.id(), path);
        plugin.saveConfig();
    }

    private void saveEquipment(String id, String path) {
        EquipmentSet set = equipment.get(id);
        if (set == null) return;
        plugin.getConfig().set(path + ".equipment.helmet", List.of(set.helmet().serialize()));
        plugin.getConfig().set(path + ".equipment.chest", List.of(set.chest().serialize()));
        plugin.getConfig().set(path + ".equipment.legs", List.of(set.legs().serialize()));
        plugin.getConfig().set(path + ".equipment.boots", List.of(set.boots().serialize()));
        plugin.getConfig().set(path + ".equipment.main", List.of(set.main().serialize()));
        plugin.getConfig().set(path + ".equipment.off", List.of(set.off().serialize()));
    }

    private void loadEquipment(String id, String path) {
        EquipmentSet set = new EquipmentSet(
                loadItem(plugin.getConfig().getMapList(path + ".equipment.helmet")),
                loadItem(plugin.getConfig().getMapList(path + ".equipment.chest")),
                loadItem(plugin.getConfig().getMapList(path + ".equipment.legs")),
                loadItem(plugin.getConfig().getMapList(path + ".equipment.boots")),
                loadItem(plugin.getConfig().getMapList(path + ".equipment.main")),
                loadItem(plugin.getConfig().getMapList(path + ".equipment.off")));
        equipment.put(id, set);
    }

    private ItemStack loadItem(List<Map<?, ?>> serialized) {
        if (serialized.isEmpty()) return new ItemStack(Material.AIR);
        try {
            Map<?, ?> raw = serialized.get(0);
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) raw;
            return ItemStack.deserialize(map);
        } catch (Exception ignored) {
            return new ItemStack(Material.AIR);
        }
    }

    private EntityType nextEntityType(EntityType current) {
        List<EntityType> available = new ArrayList<>();
        for (String name : plugin.getConfig().getStringList("boss-settings.entity-types")) {
            try {
                EntityType type = EntityType.valueOf(name.toUpperCase(Locale.ROOT));
                if (isBossEntityType(type) && !available.contains(type)) available.add(type);
                else plugin.getLogger().warning("Ignoring invalid boss entity type: " + name);
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring unknown boss entity type: " + name);
            }
        }
        if (available.isEmpty()) {
            available.addAll(List.of(EntityType.ZOMBIE, EntityType.SKELETON,
                    EntityType.ENDERMAN, EntityType.BLAZE, EntityType.WITHER_SKELETON));
        }
        int currentIndex = available.indexOf(current);
        return available.get((currentIndex + 1 + available.size()) % available.size());
    }

    private boolean isBossEntityType(EntityType type) {
        Class<? extends Entity> entityClass = type.getEntityClass();
        return type != EntityType.PLAYER && entityClass != null
                && LivingEntity.class.isAssignableFrom(entityClass);
    }

    private String formatTicks(int ticks) {
        long seconds = Math.max(1, ticks / 20L);
        if (seconds >= 60) return (seconds / 60) + " мин.";
        return seconds + " сек.";
    }

    private String formatDuration(int seconds) {
        if (seconds < 60) return seconds + " сек.";
        int minutes = seconds / 60;
        int remainder = seconds % 60;
        return remainder == 0 ? minutes + " мин."
                : minutes + " мин. " + remainder + " сек.";
    }

    private String formatLocation(BossDefinition boss) {
        return boss.world() + " [" + (int) boss.x() + ", " + (int) boss.y()
                + ", " + (int) boss.z() + "]";
    }

    private void tickSpawns() {
        if (reconciling) return;
        long now = System.currentTimeMillis();
        for (BossDefinition boss : new ArrayList<>(bosses.values())) {
            if (!boss.enabled()) continue;
            Long next = nextSpawnAt.get(boss.id());
            if (next == null) {
                long firstSpawnAt = now + boss.spawnIntervalTicks() * 50L;
                nextSpawnAt.put(boss.id(), firstSpawnAt);
                int intervalSeconds = boss.spawnIntervalTicks() / 20;
                lastCountdownSeconds.put(boss.id(), intervalSeconds);
                announceTimer(boss, intervalSeconds);
                continue;
            }
            if (now < next) {
                announceCountdown(boss, next, now);
                continue;
            }
            nextSpawnAt.put(boss.id(), now + boss.spawnIntervalTicks() * 50L);
            int intervalSeconds = boss.spawnIntervalTicks() / 20;
            lastCountdownSeconds.put(boss.id(), intervalSeconds);
            if (skipNextSpawn.remove(boss.id())) {
                announceTimer(boss, intervalSeconds);
                continue;
            }
            if (pendingAutoSpawns.containsKey(boss.id())) {
                logAutoSpawnFailure(boss, "предыдущий поиск точки спавна ещё выполняется");
                continue;
            }
            int active = activeCounts.getOrDefault(boss.id(), 0);
            if (active >= boss.maxActive()) {
                logAutoSpawnFailure(boss, "достигнут лимит активных боссов: "
                        + active + "/" + boss.maxActive());
                continue;
            }
            int online = Bukkit.getOnlinePlayers().size();
            int minOnline = getBossSetting(boss.id(), "min-online", 0);
            int maxOnline = getBossSetting(boss.id(), "max-online", 100);
            if (online < minOnline || online > maxOnline) {
                logAutoSpawnFailure(boss, "число игроков вне допустимого диапазона: "
                        + online + " (требуется " + minOnline + "-" + maxOnline + ")");
                continue;
            }
            scheduleAutoSpawn(boss);
            announceTimer(boss, intervalSeconds);
        }
    }

    private void announceCountdown(BossDefinition boss, long nextSpawn, long now) {
        int remaining = Math.max(0, (int) Math.ceil((nextSpawn - now) / 1000.0));
        int previous = lastCountdownSeconds.getOrDefault(boss.id(),
                boss.spawnIntervalTicks() / 20);
        lastCountdownSeconds.put(boss.id(), remaining);

        int threshold = plugin.getConfig().getIntegerList("boss-settings.countdown-seconds")
                .stream()
                .filter(seconds -> seconds > 0 && previous > seconds && remaining <= seconds)
                .min(Integer::compareTo)
                .orElse(-1);
        if (threshold < 0) return;

        String message = getBossSetting(boss.id(), "messages.countdown", "");
        if (message.isBlank()) return;
        sendBroadcast(formatMessage(message, boss, Map.of(
                "seconds", Integer.toString(threshold),
                "duration", formatDuration(threshold),
                "world", boss.world(),
                "x", Integer.toString((int) boss.x()),
                "y", Integer.toString((int) boss.y()),
                "z", Integer.toString((int) boss.z()))));
    }

    private void logAutoSpawnFailure(BossDefinition boss, String reason) {
        plugin.getLogger().warning("Автоматический спавн босса «" + boss.id()
                + "» не выполнен: " + reason);
    }

    private void scheduleAutoSpawn(BossDefinition boss) {
        SpawnRequest request = new SpawnRequest();
        if (pendingAutoSpawns.putIfAbsent(boss.id(), request) != null) return;
        World world = Bukkit.getWorld(boss.world());
        if (world == null) {
            pendingAutoSpawns.remove(boss.id(), request);
            logAutoSpawnFailure(boss, "мир «" + boss.world() + "» не загружен или не существует");
            return;
        }
        Location center = new Location(world, boss.x(), boss.y(), boss.z());
        try {
            plugin.getServer().getRegionScheduler().run(plugin, center, task -> {
            try {
                if (request.isCancelled()) return;
                if (!isAllowedTime(world, boss)) {
                    request.recordFailure("не подходит время суток (настройка: "
                            + getBossSetting(boss.id(), "time", "ANY") + ")");
                    return;
                }
                Structure structure = null;
                String structureId = getBossSetting(boss.id(), "structure", "ANY");
                int centerX = (int) Math.round(boss.x());
                int centerZ = (int) Math.round(boss.z());
                if (!structureId.equalsIgnoreCase("ANY")) {
                    structure = Registry.STRUCTURE.get(NamespacedKey.minecraft(
                            structureId.toLowerCase(Locale.ROOT)));
                    if (structure == null) {
                        request.recordFailure("неизвестный тип структуры: " + structureId);
                        return;
                    }
                    if (!world.canGenerateStructures()) {
                        request.recordFailure("в мире отключена генерация структур");
                        return;
                    }
                    int searchChunks = Math.max(1,
                            Math.min(64, (int) Math.ceil(boss.spawnRadius() / 16.0)));
                    StructureSearchResult result = world.locateNearestStructure(
                            center, structure, searchChunks, false);
                    if (result == null || result.getLocation() == null) {
                        request.recordFailure("в радиусе " + boss.spawnRadius()
                                + " блоков не найдена структура " + structureId);
                        return;
                    }
                    double dx = result.getLocation().getX() - boss.x();
                    double dz = result.getLocation().getZ() - boss.z();
                    if (dx * dx + dz * dz > boss.spawnRadius() * boss.spawnRadius()) {
                        request.recordFailure("ближайшая структура находится за пределами радиуса "
                                + boss.spawnRadius());
                        return;
                    }
                    centerX = result.getLocation().getBlockX();
                    centerZ = result.getLocation().getBlockZ();
                }
                if (skipNextSpawn.remove(boss.id())) {
                    request.cancel();
                    return;
                }
                request.pendingRegions.set(24);
                Structure targetStructure = structure;
                for (int attempt = 0; attempt < 24; attempt++) {
                    double angle = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
                    double radius = targetStructure == null ? boss.spawnRadius()
                            : Math.min(16, boss.spawnRadius());
                    double distance = ThreadLocalRandom.current().nextDouble() * radius;
                    int x = (int) Math.round(centerX + Math.cos(angle) * distance);
                    int z = (int) Math.round(centerZ + Math.sin(angle) * distance);
                    Location candidate = new Location(world, x + 0.5, boss.y(), z + 0.5);
                    try {
                        plugin.getServer().getRegionScheduler().run(plugin, candidate,
                                candidateTask -> {
                                    try {
                                        if (request.isCancelled() || request.isClaimed()) return;
                                        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                                            request.recordFailure("чанк " + (x >> 4) + ","
                                                    + (z >> 4) + " не загружен");
                                            return;
                                        }
                                        Location ground = world.getHighestBlockAt(x, z)
                                                .getLocation().add(0.5, 1.0, 0.5);
                                        if (!world.getWorldBorder().isInside(ground)) {
                                            request.recordFailure("точка за пределами границы мира");
                                            return;
                                        }
                                        String biome = getBossSetting(boss.id(), "biome", "ANY");
                                        if (!biome.equals("ANY")) {
                                            org.bukkit.block.Biome selectedBiome = Registry.BIOME.get(
                                                    NamespacedKey.minecraft(
                                                            biome.toLowerCase(Locale.ROOT)));
                                            if (selectedBiome == null) {
                                                request.recordFailure("неизвестный биом: " + biome);
                                                return;
                                            }
                                            if (!world.getBiome(ground).equals(selectedBiome)) {
                                                request.recordFailure("точка не подходит по биому "
                                                        + biome);
                                                return;
                                            }
                                        }
                                        if (targetStructure != null
                                                && !world.hasStructureAt(ground, targetStructure)) {
                                            request.recordFailure("точка не находится внутри структуры "
                                                    + structureId);
                                            return;
                                        }
                                        if (!LocationSafety.isSafeStanding(ground)) {
                                            request.recordFailure("небезопасная точка спавна");
                                            return;
                                        }
                                        if (request.tryClaim()) {
                                            spawnBoss(null, boss, ground, request);
                                        }
                                    } catch (RuntimeException exception) {
                                        request.recordFailure("ошибка проверки точки: "
                                                + exception.getClass().getSimpleName());
                                        plugin.getLogger().log(Level.WARNING,
                                                "Ошибка проверки точки автоспавна босса "
                                                        + boss.id(), exception);
                                    } finally {
                                        if (request.pendingRegions.decrementAndGet() == 0) {
                                            finishAutoSpawnSearch(boss, request);
                                        }
                                    }
                                    });
                    } catch (RuntimeException exception) {
                        request.recordFailure("не удалось запланировать проверку точки");
                        plugin.getLogger().log(Level.WARNING,
                                "Не удалось запланировать проверку точки автоспавна босса "
                                        + boss.id(), exception);
                        if (request.pendingRegions.decrementAndGet() == 0) {
                            finishAutoSpawnSearch(boss, request);
                        }
                    }
                }
            } catch (RuntimeException exception) {
                request.recordFailure("ошибка поиска точки: "
                        + exception.getClass().getSimpleName());
                plugin.getLogger().log(Level.WARNING,
                        "Ошибка поиска точки автоспавна босса " + boss.id(), exception);
            } finally {
                if (request.pendingRegions.get() == 0) {
                    finishAutoSpawnSearch(boss, request);
                }
            }
            });
        } catch (RuntimeException exception) {
            pendingAutoSpawns.remove(boss.id(), request);
            logAutoSpawnFailure(boss, "не удалось запустить поиск точки спавна: "
                    + exception.getMessage());
            plugin.getLogger().log(Level.WARNING,
                    "Не удалось запланировать поиск точки автоспавна босса " + boss.id(),
                    exception);
        }
    }

    private void finishAutoSpawnSearch(BossDefinition boss, SpawnRequest request) {
        if (!request.isClaimed() && !request.isCancelled()
                && request.markFailureLogged()) {
            logAutoSpawnFailure(boss, request.failureSummary());
        }
        pendingAutoSpawns.remove(boss.id(), request);
    }

    private void unregisterActiveBoss(UUID entityId) {
        ActiveBoss active = activeBosses.remove(entityId);
        if (active == null) return;
        decrementActiveCount(active.bossId());
        if (active.ownerId() != null) decrementOwnerCount(active.ownerId());
    }

    private void spawnBoss(Player source, BossDefinition boss, Location location) {
        spawnBoss(source, boss, location, null);
    }

    private void spawnBoss(Player source, BossDefinition boss, Location location,
                           SpawnRequest request) {
        org.bukkit.World world = location.getWorld();
        if (world == null) {
            if (request != null) {
                logAutoSpawnFailure(boss, "у выбранной точки не определён мир");
            }
            return;
        }
        try {
            plugin.getServer().getRegionScheduler().run(plugin, location, task -> {
            if (request != null) {
                if (!request.beginSpawn()) return;
                pendingAutoSpawns.remove(boss.id(), request);
            }
            if (reconciling) {
                if (request != null) {
                    logAutoSpawnFailure(boss, "выполняется сверка активных боссов");
                }
                if (source != null) source.getScheduler().run(plugin,
                        sourceTask -> source.sendMessage("§eСверка боссов ещё выполняется; призыв не начат."),
                        () -> {});
                return;
            }
            BossDefinition currentBoss = bosses.get(boss.id());
            if (currentBoss == null || !currentBoss.enabled() && source == null) {
                if (request != null) {
                    logAutoSpawnFailure(boss, currentBoss == null
                            ? "конфигурация босса удалена до завершения спавна"
                            : "босс отключён в конфигурации");
                }
                return;
            }
            AtomicBoolean reserved = new AtomicBoolean();
            activeCounts.compute(currentBoss.id(), (bossId, count) -> {
                int current = count == null ? 0 : count;
                if (current >= currentBoss.maxActive()) return current;
                reserved.set(true);
                return current + 1;
            });
            if (!reserved.get()) {
                if (request != null) {
                    logAutoSpawnFailure(currentBoss, "достигнут лимит активных боссов: "
                            + currentBoss.maxActive());
                }
                if (source != null) source.getScheduler().run(plugin,
                        sourceTask -> source.sendMessage("§cДостигнут лимит активных боссов «"
                                + currentBoss.name() + "» (" + currentBoss.maxActive() + ")."), () -> {});
                return;
            }
            UUID ownerId = source == null ? null : source.getUniqueId();
            AtomicBoolean ownerReserved = new AtomicBoolean(ownerId == null);
            if (ownerId != null) {
                int ownerLimit = getBossSetting(currentBoss.id(),
                        "max-active-per-player", 2);
                activeCountsByOwner.compute(ownerId, (playerId, count) -> {
                    int current = count == null ? 0 : count;
                    if (current >= ownerLimit) return current;
                    ownerReserved.set(true);
                    return current + 1;
                });
                if (!ownerReserved.get()) {
                    decrementActiveCount(currentBoss.id());
                    source.getScheduler().run(plugin,
                            sourceTask -> source.sendMessage("§cДостигнут лимит активных боссов "
                                    + "на игрока (" + ownerLimit + ")."), () -> {});
                    return;
                }
            }

            LivingEntity entity;
            try {
                entity = (LivingEntity) world.spawnEntity(location, currentBoss.entityType());
            } catch (Exception exception) {
                decrementActiveCount(currentBoss.id());
                if (ownerId != null) decrementOwnerCount(ownerId);
                plugin.getLogger().log(Level.SEVERE,
                        "Could not spawn boss " + currentBoss.id(), exception);
                if (request != null) {
                    logAutoSpawnFailure(currentBoss, "сервер не смог создать сущность "
                            + currentBoss.entityType() + ": " + exception.getMessage());
                }
                if (source != null) source.getScheduler().run(plugin,
                        sourceTask -> source.sendMessage(
                                "§cНе удалось призвать босса: " + exception.getMessage()),
                        () -> {});
                return;
            }
            try {
                String resolvedName = resolveBossText(currentBoss.name(), entity);
                entity.customName(LegacyComponentSerializer.legacySection().deserialize(
                        resolveBossText(getBossSetting(currentBoss.id(), "prefix", "§c☠ ")
                                + resolvedName, entity)));
                entity.setCustomNameVisible(true);
                entity.getPersistentDataContainer().set(BOSS_ID_KEY,
                        PersistentDataType.STRING, currentBoss.id());
                storeBossOrigin(entity, entity.getLocation());
                entity.getPersistentDataContainer().set(BOSS_PHASE_KEY,
                        PersistentDataType.BYTE, (byte) 0);
                if (ownerId != null) {
                    entity.getPersistentDataContainer().set(BOSS_OWNER_KEY,
                            PersistentDataType.STRING, ownerId.toString());
                }
                AttributeInstance health = entity.getAttribute(Attribute.MAX_HEALTH);
                if (health != null) {
                    health.setBaseValue(currentBoss.health());
                    entity.setHealth(currentBoss.health());
                }
                AttributeInstance damage = entity.getAttribute(Attribute.ATTACK_DAMAGE);
                if (damage != null) damage.setBaseValue(currentBoss.damage());
                AttributeInstance armor = entity.getAttribute(Attribute.ARMOR);
                if (armor != null) armor.setBaseValue(currentBoss.armor());

                applyEquipment(entity, currentBoss.id());
                BossSpawnEvent spawnEvent = new BossSpawnEvent(
                        entity, resolvedName, entity.getLocation().getBlock().getBiome().getKey().getKey(),
                        source == null ? BossSpawnEvent.SpawnReason.NATURAL
                                : BossSpawnEvent.SpawnReason.MANUAL,
                        currentBoss.spawnIntervalTicks() / 20,
                        getBossSetting(currentBoss.id(), "bossbar", true));
                Bukkit.getPluginManager().callEvent(spawnEvent);
                if (spawnEvent.isCancelled()) {
                    if (request != null) {
                        logAutoSpawnFailure(currentBoss,
                                "спавн отменён обработчиком BossSpawnEvent");
                    }
                    if (entity.isValid()) entity.remove();
                    decrementActiveCount(currentBoss.id());
                    if (ownerId != null) decrementOwnerCount(ownerId);
                    if (source != null) source.getScheduler().run(plugin,
                            sourceTask -> source.sendMessage("§cСпавн босса отменён обработчиком события."),
                            () -> {});
                    return;
                }
                ActiveBoss active = new ActiveBoss(currentBoss.id(), entity, false, ownerId);
                activeBosses.put(entity.getUniqueId(), active);
                startActiveBossMonitor(entity);
                playEffect(entity, getBossSetting(currentBoss.id(), "spawn-effect", "SPIRAL"), true);
                playConfiguredSound(location, currentBoss.id(), "spawn", "ENTITY_WITHER_SPAWN");
                if (source != null) source.getScheduler().run(plugin,
                        sourceTask -> source.sendMessage("§aБосс «" + resolvedName + "» призван."),
                        () -> {});
            } catch (RuntimeException exception) {
                activeBosses.remove(entity.getUniqueId());
                decrementActiveCount(currentBoss.id());
                if (ownerId != null) decrementOwnerCount(ownerId);
                if (entity.isValid()) entity.remove();
                plugin.getLogger().log(Level.SEVERE,
                        "Could not initialize boss " + currentBoss.id(), exception);
                if (request != null) {
                    logAutoSpawnFailure(currentBoss, "ошибка подготовки босса: "
                            + exception.getMessage());
                }
                if (source != null) source.getScheduler().run(plugin,
                        sourceTask -> source.sendMessage(
                                "§cНе удалось подготовить босса: " + exception.getMessage()),
                        () -> {});
            }
            });
        } catch (RuntimeException exception) {
            if (request != null) {
                logAutoSpawnFailure(boss, "не удалось запланировать создание сущности: "
                        + exception.getMessage());
            }
            plugin.getLogger().log(Level.WARNING,
                    "Не удалось запланировать спавн босса " + boss.id(), exception);
        }
    }

    private void decrementActiveCount(String bossId) {
        activeCounts.compute(bossId, (id, count) ->
                count == null || count <= 1 ? 0 : count - 1);
    }

    private void decrementOwnerCount(UUID ownerId) {
        activeCountsByOwner.compute(ownerId, (id, count) ->
                count == null || count <= 1 ? 0 : count - 1);
    }

    private String resolveBossText(String text, LivingEntity entity) {
        World world = entity.getWorld();
        String biome = entity.getLocation().getBlock().getBiome().getKey().getKey();
        long worldTime = world.getTime() % 24_000;
        String time = worldTime < 12_000 ? "day" : "night";
        return text.replace("{world}", world.getName())
                .replace("{biome}", biome)
                .replace("{time}", time);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossRageDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity entity)) return;
        if (!entity.getPersistentDataContainer().has(BOSS_ID_KEY, PersistentDataType.STRING)
                || entity.getPersistentDataContainer().has(RAGE_SOUND_USED_KEY,
                PersistentDataType.BYTE)) return;
        AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null) return;
        double threshold = maxHealth.getValue() * 0.25;
        if (entity.getHealth() - event.getFinalDamage() > threshold) return;

        entity.getScheduler().run(plugin, task -> {
            if (!entity.isValid() || entity.isDead()
                    || entity.getHealth() > threshold
                    || entity.getPersistentDataContainer().has(RAGE_SOUND_USED_KEY,
                    PersistentDataType.BYTE)) return;
            entity.getPersistentDataContainer().set(RAGE_SOUND_USED_KEY,
                    PersistentDataType.BYTE, (byte) 1);
            String soundName = getBossSetting(
                    entity.getPersistentDataContainer().get(BOSS_ID_KEY,
                            PersistentDataType.STRING), "sounds.rage", "ENTITY_RAVAGER_ROAR");
            Sound sound = getSound(soundName);
            if (sound == null) {
                plugin.getLogger().warning("Invalid low-health sound for boss: " + soundName);
                return;
            }
            entity.getWorld().playSound(entity.getLocation(), sound, 1.0f, 0.8f);
        }, () -> {});
    }

    private void applyEquipment(LivingEntity entity, String bossId) {
        EquipmentSet set = equipment.get(bossId);
        if (set == null) return;
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return;
        equipment.setHelmet(copyOrAir(set.helmet()));
        equipment.setChestplate(copyOrAir(set.chest()));
        equipment.setLeggings(copyOrAir(set.legs()));
        equipment.setBoots(copyOrAir(set.boots()));
        equipment.setItemInMainHand(copyOrAir(set.main()));
        equipment.setItemInOffHand(copyOrAir(set.off()));
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        String id = entity.getPersistentDataContainer()
                .get(BOSS_ID_KEY, PersistentDataType.STRING);
        if (id == null) return;
        BossDefinition boss = bosses.get(id);
        if (boss == null) return;

        event.getDrops().clear();
        dropBossLoot(entity, boss);
        unregisterActiveBoss(entity.getUniqueId());
        playEffect(entity, getBossSetting(boss.id(), "death-effect", "BURST"), false);
        playConfiguredSound(entity.getLocation(), boss.id(), "death", "ENTITY_WITHER_DEATH");
    }

    private void dropBossLoot(LivingEntity entity, BossDefinition boss) {
        for (LootEntry entry : BossLoot.roll(boss.loot(), ThreadLocalRandom.current())) {
            dropMultipliedLoot(entity, boss, entry.item());
        }
    }

    private void startActiveBossMonitor(LivingEntity entity) {
        UUID entityId = entity.getUniqueId();
        entity.getScheduler().runAtFixedRate(plugin, task -> {
            if (entity.isValid() && !entity.isDead()) {
                String bossId = entity.getPersistentDataContainer().get(BOSS_ID_KEY,
                        PersistentDataType.STRING);
                BossDefinition boss = bossId == null ? null : bosses.get(bossId);
                if (boss != null) {
                    keepBossInsideArena(entity, boss);
                    updateBossPhase(entity, boss);
                }
                return;
            }
            task.cancel();
            unregisterActiveBoss(entityId);
        }, () -> unregisterActiveBoss(entityId), 1L, 5L);
    }

    private void storeBossOrigin(LivingEntity entity, Location location) {
        if (location.getWorld() == null) return;
        entity.getPersistentDataContainer().set(BOSS_ORIGIN_WORLD_KEY,
                PersistentDataType.STRING, location.getWorld().getName());
        entity.getPersistentDataContainer().set(BOSS_ORIGIN_X_KEY,
                PersistentDataType.DOUBLE, location.getX());
        entity.getPersistentDataContainer().set(BOSS_ORIGIN_Y_KEY,
                PersistentDataType.DOUBLE, location.getY());
        entity.getPersistentDataContainer().set(BOSS_ORIGIN_Z_KEY,
                PersistentDataType.DOUBLE, location.getZ());
    }

    private Location getBossOrigin(LivingEntity entity) {
        var data = entity.getPersistentDataContainer();
        String worldName = data.get(BOSS_ORIGIN_WORLD_KEY, PersistentDataType.STRING);
        Double x = data.get(BOSS_ORIGIN_X_KEY, PersistentDataType.DOUBLE);
        Double y = data.get(BOSS_ORIGIN_Y_KEY, PersistentDataType.DOUBLE);
        Double z = data.get(BOSS_ORIGIN_Z_KEY, PersistentDataType.DOUBLE);
        if (worldName == null || x == null || y == null || z == null) return null;
        World world = Bukkit.getWorld(worldName);
        return world == null ? null : new Location(world, x, y, z);
    }

    private void keepBossInsideArena(LivingEntity entity, BossDefinition boss) {
        Location origin = getBossOrigin(entity);
        if (origin == null) {
            storeBossOrigin(entity, entity.getLocation());
            return;
        }
        Location current = entity.getLocation();
        if (origin.getWorld().equals(current.getWorld())
                && current.distanceSquared(origin) <= BOSS_ARENA_RADIUS * BOSS_ARENA_RADIUS) return;

        long now = System.currentTimeMillis();
        long lastMessage = entity.getPersistentDataContainer().getOrDefault(
                BOSS_ARENA_MESSAGE_KEY, PersistentDataType.LONG, 0L);
        if (now - lastMessage >= 10_000L) {
            entity.getPersistentDataContainer().set(BOSS_ARENA_MESSAGE_KEY,
                    PersistentDataType.LONG, now);
            sendBossMessage(boss, "leash", Map.of(
                    "radius", Integer.toString((int) BOSS_ARENA_RADIUS),
                    "world", origin.getWorld().getName(),
                    "x", Integer.toString(origin.getBlockX()),
                    "y", Integer.toString(origin.getBlockY()),
                    "z", Integer.toString(origin.getBlockZ())));
        }

        entity.getWorld().spawnParticle(org.bukkit.Particle.SOUL,
                current.clone().add(0, 1, 0), 24, 0.6, 0.8, 0.6, 0.08);
        entity.getWorld().playSound(current, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 1.0f, 0.7f);
        if (!entity.teleport(origin)) {
            Vector pull = origin.toVector().subtract(current.toVector());
            if (pull.lengthSquared() > 0) entity.setVelocity(pull.normalize().multiply(0.8));
            return;
        }
        Bukkit.getRegionScheduler().run(plugin, origin, task -> {
            origin.getWorld().spawnParticle(org.bukkit.Particle.SOUL,
                    origin.clone().add(0, 1, 0), 36, 0.8, 1.0, 0.8, 0.1);
            origin.getWorld().playSound(origin, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE,
                    1.0f, 0.6f);
        });
    }

    private void updateBossPhase(LivingEntity entity, BossDefinition boss) {
        AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null || maxHealth.getValue() <= 0) return;
        double healthRatio = entity.getHealth() / maxHealth.getValue();
        byte phase = entity.getPersistentDataContainer().getOrDefault(
                BOSS_PHASE_KEY, PersistentDataType.BYTE, (byte) 0);
        if (phase < 1 && healthRatio <= 0.66) {
            entity.getPersistentDataContainer().set(BOSS_PHASE_KEY,
                    PersistentDataType.BYTE, (byte) 1);
            entity.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                    Integer.MAX_VALUE, 0, false, true));
            entity.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH,
                    Integer.MAX_VALUE, 0, false, true));
            entity.getWorld().spawnParticle(org.bukkit.Particle.FLAME,
                    entity.getLocation().add(0, 1, 0), 30, 0.7, 0.8, 0.7, 0.08);
            entity.getWorld().playSound(entity.getLocation(),
                    Sound.ENTITY_RAVAGER_ROAR, 1.0f, 1.1f);
            sendBossMessage(boss, "phase2", Map.of("phase", "2",
                    "health", Integer.toString((int) Math.ceil(healthRatio * 100))));
            if (getBossSetting(boss.id(), "ability.enabled", true)) {
                activateAbility(entity, boss);
            }
            phase = 1;
        }
        if (phase < 2 && healthRatio <= 0.33) {
            entity.getPersistentDataContainer().set(BOSS_PHASE_KEY,
                    PersistentDataType.BYTE, (byte) 2);
            entity.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                    Integer.MAX_VALUE, 1, false, true));
            entity.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH,
                    Integer.MAX_VALUE, 1, false, true));
            entity.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,
                    Integer.MAX_VALUE, 0, false, true));
            entity.getWorld().spawnParticle(org.bukkit.Particle.SOUL,
                    entity.getLocation().add(0, 1, 0), 48, 0.9, 1.0, 0.9, 0.12);
            entity.getWorld().playSound(entity.getLocation(),
                    Sound.ENTITY_WARDEN_ROAR, 1.2f, 0.65f);
            sendBossMessage(boss, "phase3", Map.of("phase", "3",
                    "health", Integer.toString((int) Math.ceil(healthRatio * 100))));
            if (getBossSetting(boss.id(), "ability.enabled", true)) {
                activateAbility(entity, boss);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossAbilityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity entity)) return;
        String id = entity.getPersistentDataContainer().get(BOSS_ID_KEY,
                PersistentDataType.STRING);
        if (id == null || !getBossSetting(id, "ability.enabled", true)) return;
        if (entity.getPersistentDataContainer().has(ABILITY_USED_KEY, PersistentDataType.BYTE)) return;

        AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null) return;
        double remainingHealth = Math.max(0, entity.getHealth() - event.getFinalDamage());
        double threshold = maxHealth.getValue()
                * getBossSetting(id, "ability.threshold", 50) / 100.0;
        if (remainingHealth > threshold) return;

        BossDefinition boss = bosses.get(id);
        if (boss == null) return;
        entity.getScheduler().run(plugin, task -> {
            if (!entity.isValid() || entity.isDead() || entity.getHealth() > threshold
                    || entity.getPersistentDataContainer()
                    .has(ABILITY_USED_KEY, PersistentDataType.BYTE)) return;
            entity.getPersistentDataContainer().set(ABILITY_USED_KEY,
                    PersistentDataType.BYTE, (byte) 1);
            activateAbility(entity, boss);
        }, () -> {});
    }

    @EventHandler
    public void onBossChunkLoad(ChunkLoadEvent event) {
        registerBossesInChunk(event.getChunk());
    }

    private void beginReconcile(org.bukkit.command.CommandSender sender) {
        cancelReconcile();
        long generation = ++reconcileGeneration;
        reconciling = true;
        long startedAt = System.currentTimeMillis();
        AtomicInteger totalChunks = new AtomicInteger();
        AtomicInteger found = new AtomicInteger();
        AtomicInteger registered = new AtomicInteger();
        AtomicInteger orphaned = new AtomicInteger();
        AtomicInteger pendingChunks = new AtomicInteger();
        AtomicInteger packages = new AtomicInteger();
        AtomicBoolean timeoutLogged = new AtomicBoolean();
        reconcileInitTask = Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            if (generation != reconcileGeneration) return;
            reconcileInitTask = null;
            Deque<LoadedChunk> chunks = new ArrayDeque<>();
            for (World world : Bukkit.getWorlds()) {
                for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                    chunks.addLast(new LoadedChunk(world, chunk.getX(), chunk.getZ()));
                }
            }
            totalChunks.set(chunks.size());
            plugin.getLogger().info("Boss reconciliation started for "
                    + totalChunks.get() + " loaded chunks.");
            if (sender != null) {
                sendToSender(sender, "§eНачата сверка боссов: загруженных чанков "
                        + totalChunks.get() + ".");
            }
            if (chunks.isEmpty()) {
                finishReconcile(generation, sender, startedAt, found, registered, orphaned);
                return;
            }

            reconcileTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, scanTask -> {
                if (generation != reconcileGeneration) {
                    scanTask.cancel();
                    return;
                }
                if (System.currentTimeMillis() - startedAt > TimeUnit.SECONDS.toMillis(120)
                        && timeoutLogged.compareAndSet(false, true)) {
                    plugin.getLogger().warning("Boss reconciliation has exceeded 120 seconds; "
                            + "continuing in bounded batches.");
                }
                int scheduled = 0;
                for (int i = 0; i < 8; i++) {
                    LoadedChunk loadedChunk = chunks.pollFirst();
                    if (loadedChunk == null) break;
                    scheduled++;
                    pendingChunks.incrementAndGet();
                    World world = loadedChunk.world();
                    int chunkX = loadedChunk.x();
                    int chunkZ = loadedChunk.z();
                    Location regionLocation = new Location(world, chunkX << 4, 0, chunkZ << 4);
                    plugin.getServer().getRegionScheduler().run(plugin, regionLocation,
                            regionTask -> {
                                try {
                                    if (generation != reconcileGeneration
                                            || !world.isChunkLoaded(chunkX, chunkZ)) return;
                                    ReconcileChunkResult result =
                                            registerBossesInChunk(world.getChunkAt(chunkX, chunkZ));
                                    found.addAndGet(result.found());
                                    registered.addAndGet(result.registered());
                                    orphaned.addAndGet(result.orphaned());
                                } finally {
                                    pendingChunks.decrementAndGet();
                                }
                            });
                }
                if (scheduled > 0) {
                    int currentPackage = packages.incrementAndGet();
                    if (currentPackage % 25 == 0) {
                        plugin.getLogger().info("Boss reconciliation progress: "
                                + (totalChunks.get() - chunks.size()) + "/"
                                + totalChunks.get() + " chunks queued.");
                    }
                }
                if (chunks.isEmpty()) {
                    scanTask.cancel();
                    reconcileTask = null;
                    if (pendingChunks.get() == 0) {
                        finishReconcile(generation, sender, startedAt,
                                found, registered, orphaned);
                    } else {
                        reconcileTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(
                                plugin, completionTask -> {
                                    if (generation != reconcileGeneration) {
                                        completionTask.cancel();
                                        return;
                                    }
                                    if (pendingChunks.get() != 0) return;
                                    completionTask.cancel();
                                    reconcileTask = null;
                                    finishReconcile(generation, sender, startedAt,
                                            found, registered, orphaned);
                                }, 1L, 1L);
                    }
                }
            }, 1L, 1L);
        });
    }

    private void finishReconcile(long generation, org.bukkit.command.CommandSender sender,
                                 long startedAt, AtomicInteger found,
                                 AtomicInteger registered, AtomicInteger orphaned) {
        if (generation != reconcileGeneration) return;
        reconciling = false;
        long durationSeconds = Math.max(0,
                (System.currentTimeMillis() - startedAt) / 1000);
        String result = "Boss reconciliation finished: found=" + found.get()
                + ", registered=" + registered.get() + ", orphaned=" + orphaned.get()
                + ", duration=" + durationSeconds + "s.";
        plugin.getLogger().info(result);
        if (sender != null) {
            sendToSender(sender, "§aСверка завершена. Найдено: " + found.get()
                    + ", зарегистрировано: " + registered.get()
                    + ", без конфигурации: " + orphaned.get()
                    + ", время: " + durationSeconds + "с.");
        }
    }

    private void cancelReconcile() {
        if (reconcileInitTask != null) {
            reconcileInitTask.cancel();
            reconcileInitTask = null;
        }
        if (reconcileTask != null) {
            reconcileTask.cancel();
            reconcileTask = null;
        }
        reconcileGeneration++;
        reconciling = false;
    }

    private ReconcileChunkResult registerBossesInChunk(org.bukkit.Chunk chunk) {
        int found = 0;
        int registered = 0;
        int orphaned = 0;
        for (Entity entity : chunk.getEntities()) {
            if (!(entity instanceof LivingEntity living)) continue;
            String id = living.getPersistentDataContainer().get(BOSS_ID_KEY,
                    PersistentDataType.STRING);
            if (id == null) continue;
            found++;
            if (!bosses.containsKey(id)) {
                orphanBosses.put(living.getUniqueId(), living);
                orphaned++;
                continue;
            }
            orphanBosses.remove(living.getUniqueId());
            UUID ownerId = null;
            String ownerValue = living.getPersistentDataContainer()
                    .get(BOSS_OWNER_KEY, PersistentDataType.STRING);
            if (ownerValue != null) {
                try {
                    ownerId = UUID.fromString(ownerValue);
                } catch (IllegalArgumentException exception) {
                    plugin.getLogger().warning("Invalid owner UUID stored on boss " + id);
                }
            }
            ActiveBoss active = new ActiveBoss(id, living, true, ownerId);
            if (activeBosses.putIfAbsent(living.getUniqueId(), active) == null) {
                activeCounts.merge(id, 1, Integer::sum);
                if (ownerId != null) activeCountsByOwner.merge(ownerId, 1, Integer::sum);
                startActiveBossMonitor(living);
                registered++;
            }
        }
        return new ReconcileChunkResult(found, registered, orphaned);
    }

        private void activateAbility(LivingEntity bossEntity, BossDefinition boss) {
            Location center = bossEntity.getLocation();
            List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
            if (players.isEmpty()) {
                executeAbility(bossEntity, boss, center, List.of());
                return;
            }
            Map<UUID, PlayerSnapshot> nearby = new ConcurrentHashMap<>();
            AtomicInteger pending = new AtomicInteger(players.size());
            Runnable finish = () -> {
                if (pending.decrementAndGet() != 0) return;
                bossEntity.getScheduler().run(plugin, task -> {
                    if (bossEntity.isValid() && !bossEntity.isDead()) {
                        executeAbility(bossEntity, boss, center, new ArrayList<>(nearby.values()));
                    }
                }, () -> {});
            };
            for (Player player : players) {
                player.getScheduler().run(plugin, task -> {
                    if (player.isOnline() && player.getWorld().equals(center.getWorld())) {
                        Location location = player.getLocation();
                        if (location.distanceSquared(center) <= 24 * 24) {
                            nearby.put(player.getUniqueId(),
                                    new PlayerSnapshot(player, location.clone()));
                        }
                    }
                    finish.run();
                }, finish::run);
            }
        }

        private void executeAbility(LivingEntity bossEntity, BossDefinition boss,
                                    Location center, List<PlayerSnapshot> nearby) {
            World world = bossEntity.getWorld();
            switch (getAbility(boss.id())) {
                case DASH -> {
                    PlayerSnapshot target = nearestPlayer(nearby, center);
                    if (target != null) {
                        Vector direction = target.location().toVector()
                                .subtract(center.toVector()).normalize();
                        bossEntity.setVelocity(direction.multiply(1.25).setY(0.45));
                    }
                }
                case PROJECTILE -> {
                    PlayerSnapshot target = nearestPlayer(nearby, center);
                    if (target != null) {
                        for (int i = -1; i <= 1; i++) {
                            Arrow arrow = world.spawn(center.clone().add(0, 1.2, 0), Arrow.class);
                            arrow.setShooter(bossEntity);
                            Vector direction = target.location().clone().add(0, 1.62, 0).toVector()
                                    .subtract(arrow.getLocation().toVector())
                                    .normalize().rotateAroundY(i * 0.18);
                            arrow.setVelocity(direction.multiply(1.4));
                            arrow.setDamage(4.0);
                        }
                    }
                }
                case MINIONS -> {
                    for (int i = 0; i < 3; i++) {
                        Location spawn = center.clone().add(
                                ThreadLocalRandom.current().nextDouble(-2, 3), 0,
                                ThreadLocalRandom.current().nextDouble(-2, 3));
                        plugin.getServer().getRegionScheduler().run(plugin, spawn,
                                task -> world.spawnEntity(spawn, EntityType.ZOMBIE));
                    }
                }
                case EXPLOSION -> world.createExplosion(center, 2.5f, false, false, bossEntity);
                case HEAL -> {
                    AttributeInstance max = bossEntity.getAttribute(Attribute.MAX_HEALTH);
                    if (max != null) bossEntity.setHealth(Math.min(max.getValue(),
                            bossEntity.getHealth() + max.getValue() * 0.25));
                    bossEntity.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,
                            100, 1, false, true));
                }
                case AURA -> {
                    for (PlayerSnapshot target : nearby) {
                        target.player().getScheduler().run(plugin, task -> {
                            if (!target.player().isOnline()
                                    || !target.player().getWorld().equals(center.getWorld())
                                    || target.player().getLocation().distanceSquared(center) > 24 * 24) return;
                            target.player().addPotionEffect(new PotionEffect(
                                    PotionEffectType.SLOWNESS, 100, 1, false, true));
                            target.player().addPotionEffect(new PotionEffect(
                                    PotionEffectType.WEAKNESS, 100, 0, false, true));
                        }, () -> {});
                    }
                }
            }
            world.playSound(center, org.bukkit.Sound.ENTITY_WARDEN_ROAR, 1.0f, 0.8f);
            world.spawnParticle(org.bukkit.Particle.SOUL, center.clone().add(0, 1, 0),
                    35, 0.7, 0.9, 0.7, 0.08);
        }

    private PlayerSnapshot nearestPlayer(List<PlayerSnapshot> players, Location center) {
            PlayerSnapshot nearest = null;
            double distance = Double.MAX_VALUE;
            for (PlayerSnapshot player : players) {
                double candidate = player.location().distanceSquared(center);
                if (candidate < distance) {
                    nearest = player;
                    distance = candidate;
                }
            }
            return nearest;
        }

        private boolean isAllowedTime(World world, BossDefinition boss) {
            String time = getBossSetting(boss.id(), "time", "ANY");
            long worldTime = world.getTime() % 24_000;
            if (time.equals("DAY") && (worldTime < 0 || worldTime >= 12_000)) return false;
            if (time.equals("NIGHT") && (worldTime < 12_000 || worldTime >= 23_000)) return false;
            return true;
        }

        private void announceTimer(BossDefinition boss, int seconds) {
            String message = getBossSetting(boss.id(), "messages.timer", "");
            if (message.isBlank()) return;
            sendBroadcast(formatMessage(message, boss, Map.of(
                    "seconds", Integer.toString(Math.max(0, seconds)),
                    "duration", formatDuration(Math.max(0, seconds)),
                    "world", boss.world(),
                    "x", Integer.toString((int) boss.x()),
                    "y", Integer.toString((int) boss.y()),
                    "z", Integer.toString((int) boss.z()))));
        }

        private void sendBossMessage(BossDefinition boss, String type, Map<String, String> values) {
            String message = getBossSetting(boss.id(), "messages." + type, "");
            if (message.isBlank()) return;
            sendBroadcast(formatMessage(message, boss, values));
        }

        String formatAnnouncement(LivingEntity entity, String type,
                                  Map<String, String> values) {
            String id = entity.getPersistentDataContainer().get(BOSS_ID_KEY,
                    PersistentDataType.STRING);
            BossDefinition boss = id == null ? null : bosses.get(id);
            if (boss == null) return "";
            String message = getBossSetting(boss.id(), "messages." + type, "");
            if (message.isBlank()
                    || (type.equals("spawn") && message.equals(DEFAULT_SPAWN_MESSAGE))
                    || (type.equals("death") && message.equals(DEFAULT_DEATH_MESSAGE))) {
                return "";
            }
            Map<String, String> placeholders = new HashMap<>(values);
            Location location = entity.getLocation();
            placeholders.putIfAbsent("world", location.getWorld().getName());
            placeholders.putIfAbsent("biome",
                    location.getBlock().getBiome().getKey().getKey());
            placeholders.putIfAbsent("time",
                    location.getWorld().getTime() % 24_000 < 12_000 ? "day" : "night");
            placeholders.putIfAbsent("boss", resolveBossText(boss.name(), entity));
            return formatMessage(message, boss, placeholders);
        }

        private String formatMessage(String message, BossDefinition boss, Map<String, String> values) {
            String formatted = message.replace("{boss}", boss.name())
                    .replace("{prefix}", getBossSetting(boss.id(), "prefix", ""));
            for (Map.Entry<String, String> value : values.entrySet()) {
                formatted = formatted.replace("{" + value.getKey() + "}", value.getValue());
            }
            return formatted.replace('&', '§');
        }

        private void sendBroadcast(String message) {
            Component component = LegacyComponentSerializer.legacySection().deserialize(message);
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    player.getScheduler().run(plugin,
                            playerTask -> player.sendMessage(component), () -> {});
                }
            });
        }

        private void playConfiguredSound(Location location, String bossId, String event,
                                         String fallback) {
            String sound = getBossSetting(bossId, "sounds." + event, fallback);
            if (sound.isBlank()) return;
            Sound soundEvent = getSound(sound);
            if (soundEvent == null) {
                plugin.getLogger().warning("Invalid sound for boss " + bossId
                        + " (" + event + "): " + sound);
                return;
            }
            location.getWorld().playSound(location, soundEvent, 1.0f, 1.0f);
        }

        private Sound getSound(String value) {
            String normalized = value.toLowerCase(Locale.ROOT);
            NamespacedKey key = normalized.contains(":")
                    ? NamespacedKey.fromString(normalized)
                    : NamespacedKey.minecraft(normalized);
            return key == null ? null : Registry.SOUND_EVENT.get(key);
        }

        private void playEffect(Entity entity, String effect, boolean spawn) {
            Location center = entity.getLocation().clone().add(0, 1.0, 0);
            World world = entity.getWorld();
            String selected = effect.toUpperCase(Locale.ROOT);
            for (int tick = 0; tick < 8; tick++) {
                int currentTick = tick;
                plugin.getServer().getRegionScheduler().runDelayed(plugin, center, task -> {
                    switch (selected) {
                        case "RING" -> {
                            for (int i = 0; i < 24; i++) {
                                double angle = 2 * Math.PI * i / 24;
                                world.spawnParticle(spawn ? org.bukkit.Particle.END_ROD
                                                : org.bukkit.Particle.FLAME,
                                        center.clone().add(Math.cos(angle) * (currentTick + 1) * 0.3,
                                                0, Math.sin(angle) * (currentTick + 1) * 0.3),
                                        1, 0, 0, 0, 0);
                            }
                        }
                        case "LIGHTNING" -> {
                            if (currentTick == 2 || currentTick == 5) {
                                world.strikeLightningEffect(center);
                            }
                        }
                        case "BURST" -> world.spawnParticle(spawn
                                        ? org.bukkit.Particle.TOTEM_OF_UNDYING
                                        : org.bukkit.Particle.EXPLOSION,
                                center, spawn ? 12 : 3, 0.4 + currentTick * 0.12,
                                0.5 + currentTick * 0.12, 0.4 + currentTick * 0.12, 0.08);
                        default -> {
                            double angle = currentTick * Math.PI / 4;
                            double radius = 0.5 + currentTick * 0.22;
                            world.spawnParticle(spawn ? org.bukkit.Particle.SOUL
                                            : org.bukkit.Particle.FLAME,
                                    center.clone().add(Math.cos(angle) * radius,
                                            currentTick * 0.25, Math.sin(angle) * radius),
                                    8, 0.12, 0.12, 0.12, 0.04);
                        }
                    }
                }, tick + 1L);
            }
        }

        private Ability getAbility(String bossId) {
            try {
                return Ability.valueOf(getBossSetting(bossId, "ability.type", "AURA"));
            } catch (IllegalArgumentException exception) {
                return Ability.AURA;
            }
        }

        private Ability nextAbility(Ability current) {
            Ability[] values = Ability.values();
            return values[(current.ordinal() + 1) % values.length];
        }

        private String nextBiome(String current) {
            List<String> biomes = new ArrayList<>();
            biomes.add("ANY");
            Registry.BIOME.keyStream()
                    .filter(key -> key.getNamespace().equals(NamespacedKey.MINECRAFT))
                    .map(key -> key.getKey().toUpperCase(Locale.ROOT))
                    .sorted()
                    .forEach(biomes::add);
            int index = biomes.indexOf(current);
            return biomes.get((index + 1 + biomes.size()) % biomes.size());
        }

        private String nextStructure(String current) {
            List<String> structures = new ArrayList<>();
            Registry.STRUCTURE.keyStream()
                    .filter(key -> key.getNamespace().equals(NamespacedKey.MINECRAFT))
                    .map(key -> key.getKey().toUpperCase(Locale.ROOT))
                    .sorted()
                    .forEach(structures::add);
            structures.add(0, "ANY");
            int index = structures.indexOf(current);
            return structures.get((index + 1 + structures.size()) % structures.size());
        }

        private String nextEffect(String current) {
            return switch (current) {
                case "SPIRAL" -> "RING";
                case "RING" -> "BURST";
                case "BURST" -> "LIGHTNING";
                default -> "SPIRAL";
            };
        }
    private void dropMultipliedLoot(LivingEntity entity, BossDefinition boss, ItemStack item) {
        int remaining = BossLoot.scaledAmount(item,
                getBossSetting(boss.id(), "loot-multiplier", 1.0),
                ThreadLocalRandom.current());
        int maxStackSize = Math.max(1, item.getMaxStackSize());
        while (remaining > 0) {
            int amount = Math.min(remaining, maxStackSize);
            ItemStack drop = item.clone();
            drop.setAmount(amount);
            entity.getWorld().dropItemNaturally(entity.getLocation(), drop);
            remaining -= amount;
        }
    }

    private static final class BossMenuHolder implements InventoryHolder {
        private final int page;

        private BossMenuHolder(int page) {
            this.page = page;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private static final class BossDeleteHolder implements InventoryHolder {
        private final String bossId;

        private BossDeleteHolder(String bossId) {
            this.bossId = bossId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private record LoadedChunk(World world, int x, int z) {}

    private static final class BossSettingsHolder implements InventoryHolder {
        private final String id;

        private BossSettingsHolder(String id) {
            this.id = id;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private static final class PositionEditorHolder implements InventoryHolder {
        private final String id;

        private PositionEditorHolder(String id) {
            this.id = id;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private static final class BossLootHolder implements InventoryHolder {
        private final String id;

        private BossLootHolder(String id) {
            this.id = id;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private static final class BossLootItemHolder implements InventoryHolder {
        private final String bossId;
        private final int menuSlot;

        private BossLootItemHolder(String bossId, int menuSlot) {
            this.bossId = bossId;
            this.menuSlot = menuSlot;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private static final class BossMessagesHolder implements InventoryHolder {
        private final String id;

        private BossMessagesHolder(String id) {
            this.id = id;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    private record ActiveBoss(String bossId, LivingEntity entity,
                              boolean reconciled, UUID ownerId) {}

    private record ReconcileChunkResult(int found, int registered, int orphaned) {}

    private record PlayerSnapshot(Player player, Location location) {}

    private record ChatEdit(String bossId, String field) {}

    private enum Ability {
        DASH("Рывок"),
        PROJECTILE("Залп снарядов"),
        MINIONS("Призыв миньонов"),
        EXPLOSION("Взрыв"),
        HEAL("Самоисцеление"),
        AURA("Аура замедления");

        private final String displayName;

        Ability(String displayName) {
            this.displayName = displayName;
        }

        String displayName() {
            return displayName;
        }
    }

    private record EquipmentSet(ItemStack helmet, ItemStack chest, ItemStack legs,
                                ItemStack boots, ItemStack main, ItemStack off) {}

    private static final class SpawnRequest {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicBoolean claimed = new AtomicBoolean();
        private final AtomicBoolean failureLogged = new AtomicBoolean();
        private final AtomicInteger pendingRegions = new AtomicInteger();
        private final ConcurrentHashMap<String, AtomicInteger> failures =
                new ConcurrentHashMap<>();
        private boolean started;

        private void recordFailure(String reason) {
            failures.computeIfAbsent(reason, ignored -> new AtomicInteger()).incrementAndGet();
        }

        private String failureSummary() {
            if (failures.isEmpty()) return "не удалось проверить ни одной точки спавна";
            return failures.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .map(entry -> entry.getKey() + " (" + entry.getValue().get() + ")")
                    .collect(Collectors.joining("; "));
        }

        private boolean markFailureLogged() {
            return failureLogged.compareAndSet(false, true);
        }

        private boolean tryClaim() {
            return !cancelled.get() && claimed.compareAndSet(false, true);
        }

        private boolean isCancelled() {
            return cancelled.get();
        }

        private boolean isClaimed() {
            return claimed.get();
        }

        private synchronized boolean beginSpawn() {
            if (cancelled.get()) return false;
            started = true;
            return true;
        }

        private synchronized boolean cancel() {
            if (started) return false;
            cancelled.set(true);
            return true;
        }
    }

}
