package ru.rytiniu;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

final class ItemStatistics implements Listener {
    private static final int MAX_ITEM_IDS_PER_PLAYER = 128;
    private static final int MAX_PLAYER_ENTRIES = 5000;

    private final RytiniuPlugin plugin;
    private final java.io.File statsFile;
    private final Map<String, Long> globalUses = new ConcurrentHashMap<>();
    private final Map<UUID, ConcurrentHashMap<String, Long>> playerUses =
            new ConcurrentHashMap<>();
    private final Set<UUID> testModePlayers = ConcurrentHashMap.newKeySet();
    private final CompletableFuture<Void> statsLoaded = new CompletableFuture<>();
    private ScheduledTask flushTask;

    ItemStatistics(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.statsFile = new java.io.File(plugin.getDataFolder(), "stats.yml");
    }

    void start() {
        String legacyStats = legacyStatsSnapshot();
        plugin.getAsyncConfigSaver().loadYamlAsync(statsFile, legacyStats, (yaml, fromFile) -> {
            loadStats(yaml);
            statsLoaded.complete(null);
            if (!fromFile) flush();
        });
        flushTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
            flush();
            cleanupInactivePlayers();
        }, 20 * 60 * 5L, 20 * 60 * 5L);
    }

    void shutdown() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        flush();
    }

    void toggleTestMode(Player player) {
        if (testModePlayers.contains(player.getUniqueId())) {
            testModePlayers.remove(player.getUniqueId());
            player.sendMessage("§eТестовый режим предметов выключен.");
        } else {
            testModePlayers.add(player.getUniqueId());
            player.sendMessage("§aТестовый режим предметов включён.");
        }
    }

    /** Публичный снимок использований игрока (профиль, контракты, плейсхолдеры). */
    public Map<String, Long> playerUses(UUID playerId) {
        Map<String, Long> raw = playerUses.get(playerId);
        return raw == null ? Map.of() : new HashMap<>(raw);
    }

    /** Публичный снимок глобальных использований. */
    public Map<String, Long> globalUses() {
        return new HashMap<>(globalUses);
    }

    public long globalUses(String itemId) {
        return globalUses.getOrDefault(itemId, 0L);
    }

    public boolean isInTestMode(UUID playerId) {
        return testModePlayers.contains(playerId);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onItemInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        String itemId = meta.getPersistentDataContainer()
                .get(AdminMenu.ITEM_ID_KEY, PersistentDataType.STRING);
        if (itemId == null || itemId.length() > 64
                || !itemId.matches("[a-z0-9._/-]+")) return;

        increment(itemId);
        incrementPlayer(event.getPlayer(), itemId);

        if (testModePlayers.contains(event.getPlayer().getUniqueId())) {
            reportTestItem(event.getPlayer(), itemId, item, event.getAction());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        testModePlayers.remove(event.getPlayer().getUniqueId());
    }

    private void increment(String itemId) {
        globalUses.merge(itemId, 1L, Long::sum);
        trimLowest(globalUses);
    }

    private void incrementPlayer(Player player, String itemId) {
        ConcurrentHashMap<String, Long> usages = playerUses.computeIfAbsent(
                player.getUniqueId(), ignored -> new ConcurrentHashMap<>());
        usages.merge(itemId, 1L, Long::sum);
        trimLowest(usages);
    }

    private void loadStats(YamlConfiguration yaml) {
        ConfigurationSection total = yaml.getConfigurationSection("item-stats.total");
        if (total != null) {
            for (String itemId : total.getKeys(false)) {
                long count = Math.max(0, total.getLong(itemId));
                if (count > 0) globalUses.merge(itemId, count, Long::sum);
            }
        }
        trimLowest(globalUses);

        ConfigurationSection players = yaml.getConfigurationSection("item-stats.players");
        if (players == null) return;
        for (String id : players.getKeys(false)) {
            UUID playerId;
            try {
                playerId = UUID.fromString(id);
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring invalid UUID in stats.yml: " + id);
                continue;
            }
            ConfigurationSection section = players.getConfigurationSection(id);
            if (section == null) continue;
            ConcurrentHashMap<String, Long> usages = playerUses.computeIfAbsent(
                    playerId, ignored -> new ConcurrentHashMap<>());
            for (String itemId : section.getKeys(false)) {
                long count = Math.max(0, section.getLong(itemId));
                if (count > 0) usages.merge(itemId, count, Long::sum);
            }
            trimLowest(usages);
        }
    }

    private String legacyStatsSnapshot() {
        YamlConfiguration legacy = new YamlConfiguration();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("item-stats");
        if (section != null) {
            for (String key : section.getKeys(true)) {
                if (section.getConfigurationSection(key) == null) {
                    legacy.set("item-stats." + key, section.get(key));
                }
            }
        }
        return legacy.saveToString();
    }

    private void trimLowest(Map<String, Long> usages) {
        while (usages.size() > MAX_ITEM_IDS_PER_PLAYER) {
            String lowest = null;
            long lowestCount = Long.MAX_VALUE;
            for (Map.Entry<String, Long> entry : usages.entrySet()) {
                if (entry.getValue() < lowestCount) {
                    lowest = entry.getKey();
                    lowestCount = entry.getValue();
                }
            }
            if (lowest == null) return;
            usages.remove(lowest);
        }
    }

    private void reportTestItem(Player player, String itemId, ItemStack item,
                                Action action) {
        ItemMeta meta = item.getItemMeta();
        int customKeys = meta == null
                ? 0 : meta.getPersistentDataContainer().getKeys().size();
        player.sendMessage("§d[TEST] §fID: §e" + itemId
                + " §7| Действие: " + action
                + " §7| Материал: " + item.getType()
                + " §7| Кол-во: " + item.getAmount()
                + " §7| PDC: " + customKeys);
        player.sendMessage("§d[TEST] §7Использований предмета сервером: §e"
                + globalUses.getOrDefault(itemId, 0L)
                + " §7| Игроком: §e"
                + playerUses.getOrDefault(player.getUniqueId(), new ConcurrentHashMap<>())
                        .getOrDefault(itemId, 0L));
    }

    void sendReport(CommandSender requester, Player target) {
        statsLoaded.thenRun(() -> target.getScheduler().run(plugin, task -> {
            String report = createReport(target);
            sendSafely(requester, target, report);
        }, () -> sendSafely(requester, target,
                "§cИгрок вышел до чтения статистики.")));
    }

    private String createReport(Player player) {
        Map<String, Long> stored = playerUses.get(player.getUniqueId());
        Map<String, Long> usages = stored == null ? Map.of() : new HashMap<>(stored);
        if (usages.isEmpty()) {
            return "§7У " + player.getName()
                    + " пока нет записей об использовании предметов.";
        }
        List<Usage> list = new ArrayList<>();
        usages.forEach((id, count) -> list.add(new Usage(id, count)));
        list.sort(Comparator.comparingLong(Usage::count).reversed()
                .thenComparing(Usage::itemId));

        StringBuilder report = new StringBuilder("§bИспользования предметов — §f")
                .append(player.getName()).append("§b:");
        for (Usage usage : list) {
            report.append("\n§7• §f").append(usage.itemId())
                    .append("§7: §e").append(usage.count());
        }
        return report.toString();
    }

    private void sendSafely(CommandSender requester, Player target, String message) {
        if (requester instanceof Player player) {
            if (player.equals(target)) player.sendMessage(message);
            else player.getScheduler().run(plugin, task ->
                    player.sendMessage(message), () -> {});
        } else {
            Bukkit.getGlobalRegionScheduler().run(plugin, task ->
                    requester.sendMessage(message));
        }
    }

    private void cleanupInactivePlayers() {
        if (playerUses.size() <= MAX_PLAYER_ENTRIES) return;
        Set<UUID> online = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) online.add(player.getUniqueId());
        playerUses.keySet().removeIf(id -> !online.contains(id));
        plugin.getLogger().info("ItemStatistics: cleaned inactive player entries; remaining "
                + playerUses.size());
    }

    private void flush() {
        plugin.getAsyncConfigSaver().updateYamlAsync(statsFile, yaml -> {
            yaml.set("item-stats.total", new LinkedHashMap<>(globalUses));
            Map<String, Map<String, Long>> players = new LinkedHashMap<>();
            playerUses.forEach((playerId, usages) ->
                    players.put(playerId.toString(), new HashMap<>(usages)));
            yaml.set("item-stats.players", players);
        });
    }

    private record Usage(String itemId, long count) {}
}