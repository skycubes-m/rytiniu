package ru.rytiniu;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Изолированная арена для теста предметов (обход КД). */
public final class TestArenaManager {
    private final RytiniuPlugin plugin;
    private final Map<UUID, Location> previousLocations = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> bypassCooldowns = new ConcurrentHashMap<>();

    public TestArenaManager(RytiniuPlugin plugin) { this.plugin = plugin; }

    public boolean isInArena(UUID playerId) { return previousLocations.containsKey(playerId); }
    public boolean bypassCooldowns(UUID playerId) { return bypassCooldowns.getOrDefault(playerId, false); }

    public void enter(Player player) {
        if (isInArena(player.getUniqueId())) {
            player.sendMessage("§eТы уже на тест-арене. /skyb test exit — выйти.");
            return;
        }
        String worldName = plugin.getConfig().getString("test-arena.world", player.getWorld().getName());
        World world = Bukkit.getWorld(worldName);
        if (world == null) world = player.getWorld();
        double x = plugin.getConfig().getDouble("test-arena.x", 0);
        double y = plugin.getConfig().getDouble("test-arena.y", 100);
        double z = plugin.getConfig().getDouble("test-arena.z", 0);
        Location arena = new Location(world, x, y, z);
        previousLocations.put(player.getUniqueId(), player.getLocation().clone());
        bypassCooldowns.put(player.getUniqueId(), true);
        player.teleportAsync(arena).thenAccept(ok -> player.getScheduler().run(plugin, t -> {
            if (ok) player.sendMessage("§aТы на тест-арене. КД отключены. /skyb test exit — выйти.");
            else player.sendMessage("§cНе удалось телепортироваться на арену.");
        }, () -> {}));
    }

    public void exit(Player player) {
        Location prev = previousLocations.remove(player.getUniqueId());
        bypassCooldowns.remove(player.getUniqueId());
        if (prev != null) player.teleportAsync(prev);
        player.sendMessage("§aТы покинул тест-арену.");
    }

    public void handleQuit(Player player) {
        Location prev = previousLocations.remove(player.getUniqueId());
        bypassCooldowns.remove(player.getUniqueId());
        // Не телепортируем — игрок уже вышел; просто чистим.
    }

    public void shutdown() {
        previousLocations.clear();
        bypassCooldowns.clear();
    }
}