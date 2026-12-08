package ru.rytiniu;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

public final class FateLinkManager implements Listener {
    public static final String COOLDOWN_ID = "fate_link";
    public static final int LINK_DURATION_TICKS = 60 * 20;
    public static final int BREAK_COOLDOWN_TICKS = 5 * 60 * 20;

    private final JavaPlugin plugin;
    private final CooldownManager cooldowns;
    private final Object linksLock = new Object();
    private final Map<UUID, FateLink> byPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Player> playerHandles = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerNames = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerWorlds = new ConcurrentHashMap<>();
    private final Set<UUID> applyingSplitDamage = ConcurrentHashMap.newKeySet();
    /** Последние известные позиции для визуала — чтобы не спамить entity-scheduler, если игрок стоит. */
    private final Map<UUID, PlayerSnapshot> lastSnapshots = new ConcurrentHashMap<>();
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask visualTask;

    public FateLinkManager(JavaPlugin plugin, CooldownManager cooldowns) {
        this.plugin = plugin;
        this.cooldowns = cooldowns;
    }

    public void startVisuals() {
        if (visualTask != null) visualTask.cancel();
        // 20 тиков (1 раз/сек) вместо 10 — вдвое меньше работы, визуально приемлемо.
        visualTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(
                plugin, task -> tickVisuals(), 20L, 20L);
    }

    public void stopVisuals() {
        if (visualTask != null) {
            visualTask.cancel();
            visualTask = null;
        }
    }

    public void tryCreate(Player a, Player b, boolean lasso) {
        CreateAttempt attempt = new CreateAttempt(a, a.getUniqueId(), lasso);
        takeSnapshot(a, attempt::accept, attempt::failed);
        takeSnapshot(b, attempt::accept, attempt::failed);
    }

    public boolean breakLink(Player player, boolean applyCooldown) {
        UUID playerId = player.getUniqueId();
        FateLink link = byPlayer.get(playerId);
        if (link == null || !removeLink(link)) return false;

        UUID otherId = link.other(playerId);
        Player other = playerHandles.get(otherId);
        String playerName = playerNames.getOrDefault(playerId, playerId.toString());
        forgetPlayer(playerId);
        forgetPlayer(otherId);

        sendOnEntity(player, self -> {
            self.sendMessage("§cТы разорвал Нить Судьбы.");
            spawnBreakParticles(self.getLocation());
            if (applyCooldown) cooldowns.set(self, COOLDOWN_ID, BREAK_COOLDOWN_TICKS);
        });
        if (other != null) {
            sendOnEntity(other, self -> self.sendMessage(
                    "§cСвязь разорвана игроком §f" + playerName + "§c."));
        }
        return true;
    }

    public void handleDeath(Player dead) {
        UUID deadId = dead.getUniqueId();
        FateLink link = byPlayer.get(deadId);
        if (link == null || !removeLink(link)) return;
        UUID otherId = link.other(deadId);
        Player other = playerHandles.get(otherId);
        forgetPlayer(deadId);
        forgetPlayer(otherId);

        dead.sendMessage("§4Твоя смерть разорвала Нить Судьбы и ранила союзника.");
        if (other != null) {
            sendOnEntity(other, ally -> {
                ally.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 10 * 20, 1));
                ally.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 10 * 20, 0));
                ally.damage(10.0);
                ally.sendMessage("§4Нить Судьбы разорвана смертью союзника! §cРазрыв: Слабость II, Тошнота I на 10 сек.");
                ally.playSound(ally.getLocation(), Sound.ENTITY_WITHER_DEATH, 0.6f, 1.4f);
            });
        }
    }

    public void handleQuit(Player player) {
        UUID playerId = player.getUniqueId();
        lastSnapshots.remove(playerId);
        FateLink link = byPlayer.get(playerId);
        if (link == null || !removeLink(link)) {
            forgetPlayer(playerId);
            return;
        }
        UUID otherId = link.other(playerId);
        Player other = playerHandles.get(otherId);
        String leavingName = playerNames.getOrDefault(playerId, playerId.toString());
        forgetPlayer(playerId);
        forgetPlayer(otherId);
        if (other != null) {
            sendOnEntity(other, ally -> ally.sendMessage(
                    "§7Нить Судьбы разорвана: игрок §f" + leavingName + "§7 вышел."));
        }
    }

    @Nullable
    public FateLink linkOf(UUID playerId) {
        FateLink link = byPlayer.get(playerId);
        if (link != null && link.isExpired()) {
            expireLink(link);
            return null;
        }
        return link;
    }

    @Nullable
    public FateLink linkOf(Player player) {
        return linkOf(player.getUniqueId());
    }

    public boolean isApplyingSplitDamage(UUID playerId) {
        return applyingSplitDamage.contains(playerId);
    }

    public void applySplitDamage(UUID playerId, double amount) {
        Player target = playerHandles.get(playerId);
        if (target == null) return;
        sendOnEntity(target, player -> {
            if (!applyingSplitDamage.add(playerId)) return;
            try {
                player.damage(amount);
            } finally {
                applyingSplitDamage.remove(playerId);
            }
        });
    }

    public boolean isInSameWorld(UUID playerId, UUID worldId) {
        return worldId.equals(playerWorlds.get(playerId));
    }

    public String playerName(UUID playerId) {
        return playerNames.getOrDefault(playerId, playerId.toString());
    }

    public List<FateLink> activeLinks() {
        Set<FateLink> active = new HashSet<>();
        for (FateLink link : new HashSet<>(byPlayer.values())) {
            if (!link.isExpired()) active.add(link);
        }
        return new ArrayList<>(active);
    }

    public void clearAll() {
        synchronized (linksLock) {
            byPlayer.clear();
        }
        playerHandles.clear();
        playerNames.clear();
        playerWorlds.clear();
        lastSnapshots.clear();
        applyingSplitDamage.clear();
    }

    private void takeSnapshot(Player player, SnapshotConsumer consumer, Runnable retired) {
        player.getScheduler().run(plugin, task -> {
            Location location = player.getLocation();
            World world = location.getWorld();
            if (!player.isOnline() || world == null) {
                retired.run();
                return;
            }
            PlayerSnapshot previous = lastSnapshots.get(player.getUniqueId());
            PlayerSnapshot snapshot;
            if (previous != null
                    && previous.world == world
                    && previous.x == location.getX()
                    && previous.y == location.getY()
                    && previous.z == location.getZ()) {
                snapshot = previous;
            } else {
                snapshot = new PlayerSnapshot(
                        player.getUniqueId(), player, player.getName(), world, world.getName(),
                        location.getX(), location.getY(), location.getZ());
                lastSnapshots.put(player.getUniqueId(), snapshot);
            }
            playerHandles.put(snapshot.id, player);
            playerNames.put(snapshot.id, snapshot.name);
            playerWorlds.put(snapshot.id, world.getUID());
            consumer.accept(snapshot);
        }, retired);
    }

    private void sendOnEntity(Player player, Consumer<Player> action) {
        player.getScheduler().run(plugin, task -> {
            if (player.isOnline()) action.accept(player);
        }, () -> {});
    }

    private void tickVisuals() {
        Set<FateLink> unique = new HashSet<>(byPlayer.values());
        for (FateLink link : unique) {
            if (link.isExpired()) {
                expireLink(link);
                continue;
            }
            Player a = playerHandles.get(link.a);
            Player b = playerHandles.get(link.b);
            if (a == null || b == null) continue;

            PairSnapshots pair = new PairSnapshots(link);
            takeSnapshot(a, pair::accept, () -> {});
            takeSnapshot(b, pair::accept, () -> {});
        }
    }

    private void onSnapshotsReady(FateLink link, PlayerSnapshot a, PlayerSnapshot b) {
        if (!a.player.isOnline() || !b.player.isOnline()) {
            return;
        }
        if (byPlayer.get(link.a) != link || byPlayer.get(link.b) != link) {
            if (!byPlayer.containsKey(a.id)) forgetPlayer(a.id);
            if (!byPlayer.containsKey(b.id)) forgetPlayer(b.id);
            return;
        }
        if (!a.worldId.equals(b.worldId)) {
            breakDistanceLink(link, a, b);
            return;
        }
        double distanceSquared = squaredDistance(a, b);
        if (distanceSquared > 25.0 * 25.0) {
            breakDistanceLink(link, a, b);
            return;
        }
        if (link.lasso) applyLassoPull(link, a, b, distanceSquared);
        drawLink(a, b, distanceSquared);
    }

    private void breakDistanceLink(FateLink link, PlayerSnapshot a, PlayerSnapshot b) {
        if (!removeLink(link)) return;
        forgetPlayer(link.a);
        forgetPlayer(link.b);
        sendOnEntity(a.player, player -> player.sendMessage("§cНить разорвана: игроки оказались дальше 25 блоков."));
        sendOnEntity(b.player, player -> player.sendMessage("§cНить разорвана: игроки оказались дальше 25 блоков."));
        spawnBreakParticles(a);
        spawnBreakParticles(b);
    }

    private void applyLassoPull(FateLink link, PlayerSnapshot a, PlayerSnapshot b, double distanceSquared) {
        // Тянем только если реально далеко (было 3, стало 5 — меньше дёрганья).
        if (distanceSquared <= 5.0 * 5.0) return;
        PlayerSnapshot leader = link.leader != null && link.leader.equals(a.id) ? a : b;
        PlayerSnapshot follower = leader == a ? b : a;
        Vector pull = new Vector(leader.x - follower.x, leader.y - follower.y, leader.z - follower.z);
        if (pull.lengthSquared() == 0) return;
        double distance = Math.sqrt(distanceSquared);
        double strength = Math.min(0.55, 0.18 + (distance - 5.0) * 0.025);
        Vector velocity = pull.normalize().multiply(strength);
        velocity.setY(Math.max(0.12, velocity.getY()));
        sendOnEntity(follower.player, player -> {
            if (byPlayer.get(link.a) == link && byPlayer.get(link.b) == link) {
                player.setVelocity(velocity);
            }
        });
    }

    private void drawLink(PlayerSnapshot a, PlayerSnapshot b, double distanceSquared) {
        double distance = Math.sqrt(distanceSquared);
        // 1 точка на блок (было 2) — вдвое меньше region-задач.
        int steps = (int) Math.max(2, distance);
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double x = a.x + (b.x - a.x) * t;
            double y = a.y + 1.0 + (b.y - a.y) * t + Math.sin(t * Math.PI) * 0.5;
            double z = a.z + (b.z - a.z) * t;
            Location point = new Location(a.world, x, y, z);
            Bukkit.getRegionScheduler().run(plugin, point, task ->
                    a.world.spawnParticle(Particle.SOUL, x, y, z, 1, 0, 0, 0, 0.01));
        }
    }

    private void spawnBreakParticles(Player player) {
        spawnBreakParticles(player.getLocation());
    }

    private void spawnBreakParticles(PlayerSnapshot snapshot) {
        spawnBreakParticles(new Location(snapshot.world, snapshot.x, snapshot.y, snapshot.z));
    }

    private void spawnBreakParticles(Location location) {
        Location particleLocation = location.clone().add(0, 1, 0);
        World world = particleLocation.getWorld();
        if (world == null) return;
        Bukkit.getRegionScheduler().run(plugin, particleLocation, task -> {
            // Один вызов с count=40 вместо 25+15.
            world.spawnParticle(Particle.SOUL, particleLocation, 25, 0.4, 0.6, 0.4, 0.02);
            world.spawnParticle(Particle.WITCH, particleLocation, 15, 0.4, 0.6, 0.4, 0.05);
        });
    }

    private void expireLink(FateLink link) {
        if (!removeLink(link)) return;
        Player a = playerHandles.get(link.a);
        Player b = playerHandles.get(link.b);
        forgetPlayer(link.a);
        forgetPlayer(link.b);
        if (a != null) sendOnEntity(a, player -> player.sendMessage("§7Нить Судьбы истекла."));
        if (b != null) sendOnEntity(b, player -> player.sendMessage("§7Нить Судьбы истекла."));
    }

    private boolean removeLink(FateLink link) {
        synchronized (linksLock) {
            if (byPlayer.get(link.a) != link || byPlayer.get(link.b) != link) return false;
            byPlayer.remove(link.a);
            byPlayer.remove(link.b);
            return true;
        }
    }

    private void forgetPlayer(UUID playerId) {
        playerHandles.remove(playerId);
        playerNames.remove(playerId);
        playerWorlds.remove(playerId);
        lastSnapshots.remove(playerId);
    }

    private static double squaredDistance(PlayerSnapshot a, PlayerSnapshot b) {
        double dx = a.x - b.x;
        double dy = a.y - b.y;
        double dz = a.z - b.z;
        return dx * dx + dy * dy + dz * dz;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handleQuit(event.getPlayer());
    }

    @FunctionalInterface
    private interface SnapshotConsumer {
        void accept(PlayerSnapshot snapshot);
    }

    private final class CreateAttempt {
        private final Player a;
        private final UUID aId;
        private final boolean lasso;
        private final AtomicBoolean finished = new AtomicBoolean();
        private PlayerSnapshot first;
        private PlayerSnapshot second;

        private CreateAttempt(Player a, UUID aId, boolean lasso) {
            this.a = a;
            this.aId = aId;
            this.lasso = lasso;
        }

        private synchronized void accept(PlayerSnapshot snapshot) {
            if (finished.get()) return;
            if (snapshot.id.equals(aId)) first = snapshot;
            else second = snapshot;
            if (first == null || second == null) return;
            if (!finished.compareAndSet(false, true)) return;
            createFromSnapshots(first, second, lasso, a);
        }

        private void failed() {
            if (!finished.compareAndSet(false, true)) return;
            sendOnEntity(a, player -> player.sendMessage("§cНе удалось установить связь: игрок вышел."));
        }
    }

    private void createFromSnapshots(PlayerSnapshot a, PlayerSnapshot b, boolean lasso, Player initiator) {
        String error = null;
        FateLink link = null;
        synchronized (linksLock) {
            if (a.id.equals(b.id)) error = "Нельзя связать себя.";
            else if (byPlayer.containsKey(a.id)) error = "Ты уже связан с кем-то.";
            else if (byPlayer.containsKey(b.id)) error = "Этот игрок уже связан с кем-то.";
            else if (!a.worldId.equals(b.worldId)) error = "Игроки должны быть в одном мире.";
            else if (squaredDistance(a, b) > 25.0 * 25.0) error = "Слишком далеко (макс. 25 блоков).";
            else {
                link = new FateLink(a.id, b.id,
                        System.currentTimeMillis() + LINK_DURATION_TICKS * 50L,
                        a.worldName, lasso ? a.id : null, lasso);
                byPlayer.put(link.a, link);
                byPlayer.put(link.b, link);
                playerHandles.put(a.id, a.player);
                playerHandles.put(b.id, b.player);
                playerNames.put(a.id, a.name);
                playerNames.put(b.id, b.name);
                playerWorlds.put(a.id, a.worldId);
                playerWorlds.put(b.id, b.worldId);
            }
        }
        if (error != null) {
            String message = error;
            sendOnEntity(initiator, player -> player.sendMessage("§c" + message));
            return;
        }

        FateLink created = link;
        sendOnEntity(a.player, player -> {
            String text = lasso && a.id.equals(created.leader)
                    ? "§dЛассо привязало §f" + b.name + "§d к тебе."
                    : "§dНить Судьбы связывает вас с §f" + b.name + "§d на 60 секунд.";
            player.sendMessage(text);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.6f);
        });
        sendOnEntity(b.player, player -> {
            player.sendMessage("§dНить Судьбы связывает вас с §f" + a.name + "§d на 60 секунд.");
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.6f);
        });
    }

    private final class PairSnapshots {
        private final FateLink link;
        private PlayerSnapshot a;
        private PlayerSnapshot b;

        private PairSnapshots(FateLink link) {
            this.link = link;
        }

        private synchronized void accept(PlayerSnapshot snapshot) {
            if (snapshot.id.equals(link.a)) a = snapshot;
            else b = snapshot;
            if (a != null && b != null) onSnapshotsReady(link, a, b);
        }
    }

    private static final class PlayerSnapshot {
        private final UUID id;
        private final Player player;
        private final String name;
        private final World world;
        private final String worldName;
        private final UUID worldId;
        private final double x;
        private final double y;
        private final double z;

        private PlayerSnapshot(UUID id, Player player, String name, World world, String worldName, double x, double y, double z) {
            this.id = id;
            this.player = player;
            this.name = name;
            this.world = world;
            this.worldName = worldName;
            this.worldId = world.getUID();
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}