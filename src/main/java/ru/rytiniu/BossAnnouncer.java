package ru.rytiniu;

import java.util.Set;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

public final class BossAnnouncer implements Listener {
    private final RytiniuPlugin plugin;
    private final ConcurrentHashMap<UUID, TrackingState> trackedBosses =
            new ConcurrentHashMap<>();

    private volatile boolean naturalSpawnAnnouncements;
    private volatile boolean manualSpawnAnnouncements;
    private volatile boolean deathAnnouncements;
    private volatile boolean despawnAnnouncements;
    private volatile boolean showCoordinates;
    private volatile boolean worldOnly;
    private volatile boolean trackingEnabled;
    private volatile boolean bossBarEnabled;
    private volatile int trackingRadius;
    private volatile int actionBarIntervalSeconds;

    public BossAnnouncer(RytiniuPlugin plugin) {
        this.plugin = plugin;
        reloadSettings();
    }

    public void reloadSettings() {
        naturalSpawnAnnouncements = plugin.getConfig().getBoolean(
                "announcements.natural_spawn", true);
        manualSpawnAnnouncements = plugin.getConfig().getBoolean(
                "announcements.manual_spawn", true);
        deathAnnouncements = plugin.getConfig().getBoolean("announcements.death", true);
        despawnAnnouncements = plugin.getConfig().getBoolean("announcements.despawn", true);
        showCoordinates = plugin.getConfig().getBoolean(
                "announcements.show_coordinates", true);
        worldOnly = plugin.getConfig().getBoolean("announcements.world_only", false);
        trackingEnabled = plugin.getConfig().getBoolean("tracking.enabled", true);
        trackingRadius = Math.max(1, Math.min(512,
                plugin.getConfig().getInt("tracking.radius", 50)));
        actionBarIntervalSeconds = Math.max(1, Math.min(60,
                plugin.getConfig().getInt("tracking.actionbar_interval_seconds", 2)));
        bossBarEnabled = plugin.getConfig().getBoolean(
                "tracking.bossbar_enabled", true);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossSpawn(BossSpawnEvent event) {
        LivingEntity boss = event.getBoss();
        if (!boss.isValid()) return;

        Location location = boss.getLocation().clone();
        TrackingState state = new TrackingState(event.getBossName(),
                event.getRespawnSeconds(), location.getWorld().getName());
        TrackingState previous = trackedBosses.put(boss.getUniqueId(), state);
        if (previous != null) stopTracking(boss, previous);

        if (event.getReason() == BossSpawnEvent.SpawnReason.NATURAL
                && naturalSpawnAnnouncements) {
            String customMessage = plugin.getBossManager().formatAnnouncement(boss, "spawn",
                    Map.of("boss", event.getBossName(),
                            "x", Integer.toString(location.getBlockX()),
                            "y", Integer.toString(location.getBlockY()),
                            "z", Integer.toString(location.getBlockZ()),
                            "world", location.getWorld().getName()));
            Component message = customMessage.isBlank()
                    ? Component.text("[⚔] Внимание! Босс " + event.getBossName()
                            + " пробудился!", NamedTextColor.GOLD)
                    : LegacyComponentSerializer.legacySection().deserialize(customMessage);
            if (showCoordinates && customMessage.isBlank()) {
                message = message.append(Component.newline())
                        .append(Component.text("[📍] Мир: " + location.getWorld().getName()
                                + ", Координаты: " + coordinates(location), NamedTextColor.YELLOW));
            }
            message = message.append(Component.newline())
                    .append(Component.text("[💡] Биом: " + event.getBiome(),
                            NamedTextColor.AQUA));
            broadcast(message, location.getWorld().getName());
            playNaturalSpawnSound(location);
        } else if (event.getReason() == BossSpawnEvent.SpawnReason.MANUAL
                && manualSpawnAnnouncements) {
            String customMessage = plugin.getBossManager().formatAnnouncement(boss, "spawn",
                    Map.of("boss", event.getBossName(),
                            "x", Integer.toString(location.getBlockX()),
                            "y", Integer.toString(location.getBlockY()),
                            "z", Integer.toString(location.getBlockZ()),
                            "world", location.getWorld().getName()));
            Component message = customMessage.isBlank()
                    ? Component.text("[⚡] Администратор призвал босса "
                            + event.getBossName() + "!", NamedTextColor.YELLOW)
                    : LegacyComponentSerializer.legacySection().deserialize(customMessage);
            if (showCoordinates && customMessage.isBlank()) {
                message = message.append(Component.newline())
                        .append(Component.text("[📍] Локация: " + coordinates(location)
                                + " в мире " + location.getWorld().getName() + ".",
                                NamedTextColor.GREEN));
            }
            broadcast(message, location.getWorld().getName());
        }

        state.boss = boss;
        if (trackingEnabled) {
            startTracking(boss, event.getBossName(), state,
                    bossBarEnabled && event.isBossBarEnabled());
        }
        int lifetimeSeconds = plugin.getBossManager().getLifetimeSeconds(boss);
        if (lifetimeSeconds > 0) scheduleExpiration(boss, state, lifetimeSeconds);
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        LivingEntity boss = event.getEntity();
        TrackingState state = trackedBosses.remove(boss.getUniqueId());
        if (state == null || !state.ended.compareAndSet(false, true)) return;

        stopTrackingOnBossThread(state);
        if (!deathAnnouncements) return;

        Location location = boss.getLocation().clone();
        String killer = boss.getKiller() == null ? "неизвестным игроком"
                : boss.getKiller().getName();
        String customMessage = plugin.getBossManager().formatAnnouncement(boss, "death",
                Map.of("boss", state.bossName, "killer", killer,
                        "x", Integer.toString(location.getBlockX()),
                        "y", Integer.toString(location.getBlockY()),
                        "z", Integer.toString(location.getBlockZ()),
                        "world", location.getWorld().getName()));
        Component message = customMessage.isBlank()
                ? Component.text("[🏆] Босс " + state.bossName
                        + " был повержен игроком " + killer + "!", NamedTextColor.GOLD)
                : LegacyComponentSerializer.legacySection().deserialize(customMessage);
        if (showCoordinates) {
            message = message.append(Component.newline())
                    .append(Component.text("[📍] Место смерти: " + coordinates(location) + ".",
                            NamedTextColor.YELLOW));
        }
        message = message.append(Component.newline())
                .append(Component.text("[⏳] Следующий респавн через "
                        + formatDuration(state.respawnSeconds) + ".", NamedTextColor.GRAY));
        broadcast(message, state.worldName);
    }

    @EventHandler
    public void onBossDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity boss)) return;
        TrackingState state = trackedBosses.get(boss.getUniqueId());
        if (state == null || state.bossBar == null) return;

        boss.getScheduler().run(plugin, task -> {
            if (state.ended.get() || !boss.isValid() || boss.isDead()) return;
            updateBossBar(boss, state.bossName, state, boss.getLocation().clone());
        }, () -> {});
    }

    public void shutdown() {
        trackedBosses.forEach((id, state) -> {
            LivingEntity boss = state.boss;
            if (boss != null) stopTracking(boss, state);
        });
        trackedBosses.clear();
    }

    private void startTracking(LivingEntity boss, String bossName,
                               TrackingState state, boolean showBossBar) {
        state.boss = boss;
        UUID bossId = boss.getUniqueId();
        if (showBossBar) {
            state.bossBar = Bukkit.createBossBar(bossName, BarColor.RED, BarStyle.SOLID);
        }
        state.trackingTask = boss.getScheduler().runAtFixedRate(plugin, task -> {
            if (state.ended.get()) {
                closeBossBar(state);
                task.cancel();
                return;
            }
            if (boss.isDead()) {
                closeBossBar(state);
                task.cancel();
                return;
            }
            if (!boss.isValid()) {
                state.ended.set(true);
                trackedBosses.remove(bossId, state);
                closeBossBar(state);
                task.cancel();
                return;
            }

            Location bossLocation = boss.getLocation().clone();
            updateBossBar(boss, bossName, state, bossLocation);
            updateActionBars(boss, bossName, state, bossLocation);
        }, () -> {
            state.ended.set(true);
            trackedBosses.remove(bossId, state);
        }, 1L,
                Math.max(1L, actionBarIntervalSeconds * 20L));
    }

    private void updateBossBar(LivingEntity boss, String bossName, TrackingState state,
                               Location bossLocation) {
        BossBar bar = state.bossBar;
        if (bar == null) return;
        double maxHealth = maxHealth(boss);
        bar.setProgress(Math.max(0.0, Math.min(1.0, boss.getHealth() / maxHealth)));
        bar.setTitle(bossName + " §c" + Math.ceil(boss.getHealth())
                + " / " + Math.ceil(maxHealth) + " HP");

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.getScheduler().run(plugin, playerTask -> {
                boolean nearby = player.isOnline()
                        && player.getWorld().equals(bossLocation.getWorld())
                        && player.getLocation().distanceSquared(bossLocation)
                        <= (double) trackingRadius * trackingRadius;
                boss.getScheduler().run(plugin, bossTask -> {
                    if (state.ended.get() || !boss.isValid()) return;
                    if (nearby && state.viewers.add(player.getUniqueId())) {
                        bar.addPlayer(player);
                    } else if (!nearby && state.viewers.remove(player.getUniqueId())) {
                        bar.removePlayer(player);
                    }
                }, () -> state.viewers.remove(player.getUniqueId()));
            }, () -> state.viewers.remove(player.getUniqueId()));
        }
    }

    private void updateActionBars(LivingEntity boss, String bossName, TrackingState state,
                                  Location bossLocation) {
        if (state.ended.get() || !boss.isValid() || boss.isDead()) return;
        double health = boss.getHealth();
        double maxHealth = maxHealth(boss);
        double radiusSquared = (double) trackingRadius * trackingRadius;
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.getScheduler().run(plugin, task -> {
                if (!player.isOnline() || !player.getWorld().equals(bossLocation.getWorld())) return;
                Location playerLocation = player.getLocation();
                double distanceSquared = playerLocation.distanceSquared(bossLocation);
                if (distanceSquared > radiusSquared) return;
                int distance = (int) Math.round(Math.sqrt(distanceSquared));
                Component actionBar = Component.text("[❤] " + bossName + ": "
                        + Math.ceil(health) + "/" + Math.ceil(maxHealth) + " HP | "
                        + distance + " м.", NamedTextColor.RED);
                player.sendActionBar(actionBar);
            }, () -> {});
        }
    }

    private void scheduleExpiration(LivingEntity boss, TrackingState state,
                                   int lifetimeSeconds) {
        UUID bossId = boss.getUniqueId();
        state.lifetimeTask = boss.getScheduler().runDelayed(plugin, task -> {
            if (!boss.isValid() || boss.isDead()) {
                state.ended.set(true);
                trackedBosses.remove(bossId, state);
                return;
            }
            if (!state.ended.compareAndSet(false, true)) return;

            Location lastLocation = boss.getLocation().clone();
            trackedBosses.remove(bossId, state);
            stopTrackingOnBossThread(state);
            if (despawnAnnouncements) {
                String customMessage = plugin.getBossManager().formatAnnouncement(boss,
                        "despawn", Map.of("boss", state.bossName,
                                "x", Integer.toString(lastLocation.getBlockX()),
                                "y", Integer.toString(lastLocation.getBlockY()),
                                "z", Integer.toString(lastLocation.getBlockZ()),
                                "world", lastLocation.getWorld().getName()));
                Component message = customMessage.isBlank()
                        ? Component.text("[💨] Босс " + state.bossName
                                + " исчез, не найдя достойного противника.", NamedTextColor.GRAY)
                        : LegacyComponentSerializer.legacySection().deserialize(customMessage);
                if (showCoordinates && customMessage.isBlank()) {
                    message = message.append(Component.newline())
                            .append(Component.text("[📍] Последняя локация: "
                                    + coordinates(lastLocation) + ".", NamedTextColor.YELLOW));
                }
                broadcast(message, state.worldName);
            }
            boss.remove();
        }, () -> {
            state.ended.set(true);
            trackedBosses.remove(bossId, state);
        }, lifetimeSeconds * 20L);
    }

    private void stopTracking(LivingEntity boss, TrackingState state) {
        cancelTrackingTasks(state);
        boss.getScheduler().run(plugin, task -> closeBossBar(state), () -> {});
    }

    private void stopTrackingOnBossThread(TrackingState state) {
        cancelTrackingTasks(state);
        closeBossBar(state);
    }

    private void cancelTrackingTasks(TrackingState state) {
        if (state.trackingTask != null) state.trackingTask.cancel();
        if (state.lifetimeTask != null) state.lifetimeTask.cancel();
    }

    private void closeBossBar(TrackingState state) {
        BossBar bar = state.bossBar;
        if (bar == null) return;
        bar.removeAll();
        state.viewers.clear();
        state.bossBar = null;
    }

    private void broadcast(Component message, String worldName) {
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.getScheduler().run(plugin, playerTask -> {
                    if (player.isOnline()
                            && (!worldOnly || player.getWorld().getName().equals(worldName))) {
                        player.sendMessage(message);
                    }
                }, () -> {});
            }
        });
    }

    private void playNaturalSpawnSound(Location origin) {
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            double radiusSquared = 100.0 * 100.0;
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.getScheduler().run(plugin, playerTask -> {
                    if (!player.isOnline()
                            || !player.getWorld().equals(origin.getWorld())
                            || (worldOnly && !player.getWorld().getName()
                                    .equals(origin.getWorld().getName()))) return;
                    if (player.getLocation().distanceSquared(origin) <= radiusSquared) {
                        player.playSound(player.getLocation(),
                                Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.5f);
                    }
                }, () -> {});
            }
        });
    }

    private static double maxHealth(LivingEntity boss) {
        AttributeInstance attribute = boss.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? Math.max(1.0, boss.getHealth()) : attribute.getValue();
    }

    private static String coordinates(Location location) {
        return location.getBlockX() + ", " + location.getBlockY() + ", "
                + location.getBlockZ();
    }

    private static String formatDuration(int seconds) {
        if (seconds < 60) return seconds + " сек.";
        int minutes = seconds / 60;
        int remainder = seconds % 60;
        return remainder == 0 ? minutes + " мин."
                : minutes + " мин. " + remainder + " сек.";
    }

    private static final class TrackingState {
        private final String bossName;
        private final int respawnSeconds;
        private final String worldName;
        private final AtomicBoolean ended = new AtomicBoolean();
        private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
        private volatile LivingEntity boss;
        private volatile BossBar bossBar;
        private volatile ScheduledTask trackingTask;
        private volatile ScheduledTask lifetimeTask;

        private TrackingState(String bossName, int respawnSeconds, String worldName) {
            this.bossName = bossName;
            this.respawnSeconds = respawnSeconds;
            this.worldName = worldName;
        }
    }
}
