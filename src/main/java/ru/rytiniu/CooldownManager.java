package ru.rytiniu;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

public final class CooldownManager {
    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();

    public long remainingMillis(Player player, String abilityId) {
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

    public void set(Player player, String abilityId, int ticks) {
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
}