package ru.rytiniu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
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
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

final class ItemStatistics implements Listener {
    private static final int MAX_TRACKED_PLAYERS = 512;
    private static final int MAX_ITEM_IDS_PER_PLAYER = 128;

    private final RytiniuPlugin plugin;
    private final Map<String, Long> globalUses = new ConcurrentHashMap<>();
    private final Map<UUID, ConcurrentHashMap<String, Long>> playerUses =
            new ConcurrentHashMap<>();
    private final Set<UUID> testModePlayers = ConcurrentHashMap.newKeySet();
    private ScheduledTask flushTask;
    private final Object configLock = new Object();

    ItemStatistics(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        org.bukkit.configuration.ConfigurationSection total =
                plugin.getConfig().getConfigurationSection("item-stats.total");
        if (total != null) {
            for (String itemId : total.getKeys(false)) {
                long count = Math.max(0, total.getLong(itemId));
                if (count > 0) globalUses.put(itemId, count);
            }
        }
        trimLowest(globalUses);
        flushTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin,
                task -> flush(), 20 * 60 * 5L, 20 * 60 * 5L);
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
        if (globalUses.size() > MAX_ITEM_IDS_PER_PLAYER) {
            String lowest = null;
            long lowestCount = Long.MAX_VALUE;
            for (Map.Entry<String, Long> entry : globalUses.entrySet()) {
                if (entry.getValue() < lowestCount) {
                    lowest = entry.getKey();
                    lowestCount = entry.getValue();
                }
            }
            if (lowest != null) globalUses.remove(lowest);
        }
    }

    private void incrementPlayer(Player player, String itemId) {
        synchronized (playerUses) {
            UUID playerId = player.getUniqueId();
            ConcurrentHashMap<String, Long> map = playerUses.computeIfAbsent(
                    playerId, this::loadPlayerUses);
            map.merge(itemId, 1L, Long::sum);
            trimLowest(map);
            evictExcessPlayers(playerId);
        }
    }

    private void evictExcessPlayers(UUID protectedPlayer) {
        while (playerUses.size() > MAX_TRACKED_PLAYERS) {
            UUID evicted = null;
            for (Map.Entry<UUID, ConcurrentHashMap<String, Long>> entry
                    : playerUses.entrySet()) {
                if (!entry.getKey().equals(protectedPlayer)) {
                    evicted = entry.getKey();
                    persistPlayer(evicted, entry.getValue());
                    break;
                }
            }
            if (evicted == null) return;
            playerUses.remove(evicted);
        }
    }

    private ConcurrentHashMap<String, Long> loadPlayerUses(UUID playerId) {
        ConcurrentHashMap<String, Long> usages = new ConcurrentHashMap<>();
        synchronized (configLock) {
            String path = "item-stats.players." + playerId;
            org.bukkit.configuration.ConfigurationSection section =
                    plugin.getConfig().getConfigurationSection(path);
            if (section != null) {
                for (String itemId : section.getKeys(false)) {
                    long count = Math.max(0, section.getLong(itemId));
                    if (count > 0) usages.put(itemId, count);
                }
            }
        }
        trimLowest(usages);
        return usages;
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

    private void persistPlayer(UUID playerId, Map<String, Long> usages) {
        synchronized (configLock) {
            plugin.getConfig().set("item-stats.players." + playerId,
                    new HashMap<>(usages));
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
        target.getScheduler().run(plugin, task -> {
            String report = createReport(target);
            sendSafely(requester, target, report);
        }, () -> sendSafely(requester, target,
                "§cИгрок вышёл до чтения статистики."));
    }

    private String createReport(Player player) {
        Map<String, Long> usages;
        synchronized (playerUses) {
            usages = playerUses.computeIfAbsent(player.getUniqueId(), this::loadPlayerUses);
            evictExcessPlayers(player.getUniqueId());
            usages = new HashMap<>(usages);
        }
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

    private void flush() {
        synchronized (playerUses) {
            for (Map.Entry<UUID, ConcurrentHashMap<String, Long>> entry
                    : playerUses.entrySet()) {
                persistPlayer(entry.getKey(), entry.getValue());
            }
        }
        synchronized (configLock) {
            plugin.getConfig().set("item-stats.total",
                    new LinkedHashMap<>(globalUses));
            plugin.saveConfig();
        }
    }

    private record Usage(String itemId, long count) {}
}
