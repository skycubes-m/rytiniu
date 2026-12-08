package ru.rytiniu;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

public final class CooldownManager implements Listener {
    private final RytiniuPlugin plugin;
    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();
    private ScheduledTask cleanupTask;

    public CooldownManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        cleanupTask = plugin.getServer().getGlobalRegionScheduler().runAtFixedRate(plugin,
                task -> cleanupExpired(), 20L * 60 * 5, 20L * 60 * 5);
    }

    public void shutdown() {
        if (cleanupTask != null) {
            cleanupTask.cancel();
            cleanupTask = null;
        }
        cooldowns.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    private boolean bypass(Player player) {
        TestArenaManager arena = plugin.getTestArenaManager();
        return arena != null && arena.bypassCooldowns(player.getUniqueId());
    }

    public long remainingMillis(Player player, String abilityId) {
        if (bypass(player)) return 0L;
        Map<String, Long> map = cooldowns.get(player.getUniqueId());
        if (map == null) return 0L;
        Long until = map.get(abilityId);
        if (until == null) return 0L;
        long left = until - System.currentTimeMillis();
        if (left <= 0) {
            map.remove(abilityId);
            if (map.isEmpty()) cooldowns.remove(player.getUniqueId());
            return 0L;
        }
        return left;
    }

    public boolean isReady(Player player, String abilityId) {
        return remainingMillis(player, abilityId) <= 0L;
    }

    public boolean tryUse(Player player, String abilityId, int ticks) {
        if (bypass(player)) return true;
        long now = System.currentTimeMillis();
        long until = now + ticks * 50L;
        Map<String, Long> map = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>());
        Long prev = map.putIfAbsent(abilityId, until);
        if (prev == null) return true;
        if (prev <= now) {
            return map.replace(abilityId, prev, until);
        }
        return false;
    }

    public boolean tryUseOrMessage(Player player, String abilityId, int ticks, boolean isAdmin) {
        if (isAdmin || bypass(player)) return true;
        if (tryUse(player, abilityId, ticks)) return true;
        player.sendMessage("§cКД: " + formatRemaining(player, abilityId));
        return false;
    }

    public void set(Player player, String abilityId, int ticks) {
        if (bypass(player)) return;
        long until = System.currentTimeMillis() + ticks * 50L;
        cooldowns.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>()).put(abilityId, until);
    }

    public void clear(Player player) {
        cooldowns.remove(player.getUniqueId());
    }

    public void clear(Player player, String abilityId) {
        Map<String, Long> map = cooldowns.get(player.getUniqueId());
        if (map != null) {
            map.remove(abilityId);
            if (map.isEmpty()) cooldowns.remove(player.getUniqueId());
        }
    }

    public String formatRemaining(Player player, String abilityId) {
        long ms = remainingMillis(player, abilityId);
        if (ms <= 0) return "Готово";
        double sec = ms / 1000.0;
        if (sec >= 60) {
            long m = (long) (sec / 60);
            long s = (long) (sec % 60);
            return m + "м " + s + "с";
        }
        return String.format(java.util.Locale.ROOT, "%.1fс", sec);
    }

    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        cooldowns.entrySet().removeIf(entry -> {
            entry.getValue().values().removeIf(until -> until <= now);
            return entry.getValue().isEmpty();
        });
    }
}