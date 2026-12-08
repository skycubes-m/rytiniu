package ru.rytiniu;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

public final class GravityMace implements Listener {
    private static final String ADMIN_PERMISSION = "rytiniu.admin";
    private final RytiniuPlugin plugin;

    private final Map<UUID, Long> fieldCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeFieldEnd = new ConcurrentHashMap<>();
    private final Map<UUID, Location> fieldCenter = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> dashesLeft = new ConcurrentHashMap<>();
    private final Map<UUID, Long> dashCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastMoveCheck = new ConcurrentHashMap<>();

    private final Map<UUID, Long> ultChargeStart = new ConcurrentHashMap<>();
    private final Map<UUID, Long> ultCooldownEnd = new ConcurrentHashMap<>();
    private final Map<UUID, Long> abilitiesDisabledEnd = new ConcurrentHashMap<>();
    /** Задачи полей по игроку — удаляем при завершении, чтобы не копить мёртвые задачи. */
    private final Map<UUID, ScheduledTask> fieldTasks = new ConcurrentHashMap<>();

    public GravityMace(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isGravityMace(ItemStack item) {
        if (item == null || item.getType() != Material.MACE) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(AdminMenu.GRAVITY_MACE_KEY, PersistentDataType.BYTE);
    }

    public void shutdown() {
        for (ScheduledTask task : fieldTasks.values()) {
            try { task.cancel(); } catch (Throwable ignored) {}
        }
        fieldTasks.clear();
        fieldCooldown.clear();
        activeFieldEnd.clear();
        fieldCenter.clear();
        dashesLeft.clear();
        dashCooldown.clear();
        lastMoveCheck.clear();
        ultChargeStart.clear();
        ultCooldownEnd.clear();
        abilitiesDisabledEnd.clear();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            player.getScheduler().run(plugin, task -> player.setGravity(true), () -> {});
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        fieldCooldown.remove(id);
        activeFieldEnd.remove(id);
        fieldCenter.remove(id);
        dashesLeft.remove(id);
        dashCooldown.remove(id);
        lastMoveCheck.remove(id);
        ultChargeStart.remove(id);
        ultCooldownEnd.remove(id);
        abilitiesDisabledEnd.remove(id);
        ScheduledTask task = fieldTasks.remove(id);
        if (task != null) {
            try { task.cancel(); } catch (Throwable ignored) {}
        }
        event.getPlayer().setGravity(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        plugin.getErrorLogManager().runItemAction(event.getItem(), "gravity_mace_right_click",
                event.getPlayer(), () -> handleInteract(event));
    }

    private void handleInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (!isGravityMace(item)) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        event.setCancelled(true);

        boolean isAdmin = p.hasPermission(ADMIN_PERMISSION);
        long now = System.currentTimeMillis();

        if (ultChargeStart.containsKey(id)) return;

        if (!isAdmin) {
            if (abilitiesDisabledEnd.getOrDefault(id, 0L) > now) {
                p.sendMessage("§cСпособности молота временно недоступны.");
                return;
            }
            if (ultCooldownEnd.getOrDefault(id, 0L) > now) {
                p.sendMessage("§cУльта на перезарядке.");
                return;
            }
        }

        if (p.isSneaking()) {
            startUltCharge(p);
            return;
        }

        if (!isAdmin && fieldCooldown.getOrDefault(id, 0L) > now) {
            p.sendMessage("§cГравитационное поле на перезарядке.");
            return;
        }
        castGravityField(p, isAdmin);
    }

    private void castGravityField(Player p, boolean isAdmin) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Location center = p.getLocation().clone().add(0, 3, 0);
        fieldCenter.put(id, center);
        activeFieldEnd.put(id, now + 5000);
        if (!isAdmin) fieldCooldown.put(id, now + 15000);
        p.getWorld().playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.5f);

        for (int i = 0; i < 50; i++) {
            double angle = Math.random() * Math.PI * 2;
            double radius = Math.random() * 5;
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            double y = Math.random() * 5;
            p.getWorld().spawnParticle(Particle.ENCHANT, center.clone().add(x, y, z), 1, 0, 0, 0, 0.1);
            p.getWorld().spawnParticle(Particle.SMOKE, center.clone().add(x, y, z), 1, 0, 0, 0, 0.05);
        }

        UUID playerId = p.getUniqueId();
        FoliaEntityTasks.forNearbyEntities(plugin, center.getWorld(), center, 10, 10, 10,
                entity -> {
            if (entity instanceof LivingEntity living
                    && !entity.getUniqueId().equals(playerId)) {
                living.teleportAsync(living.getLocation().clone().add(0, 3, 0));
            }
        });

        ScheduledTask old = fieldTasks.remove(id);
        if (old != null) {
            try { old.cancel(); } catch (Throwable ignored) {}
        }
        // 10 тиков вместо 5 — вдвое меньше работы, визуально не заметно.
        ScheduledTask fieldTask = plugin.getServer().getRegionScheduler().runAtFixedRate(plugin, center, task -> {
            Long end = activeFieldEnd.get(id);
            if (end == null || end <= System.currentTimeMillis()) {
                task.cancel();
                activeFieldEnd.remove(id);
                fieldCenter.remove(id);
                fieldTasks.remove(id);
                return;
            }
            FoliaEntityTasks.forNearbyEntities(plugin, center.getWorld(), center, 5, 5, 5,
                    entity -> {
                if (entity instanceof LivingEntity living
                        && !entity.getUniqueId().equals(playerId)
                        && living.getLocation().distanceSquared(center) < 25) {
                    // Телепорт только если реально сместилось, иначе каждый тик дёргаем одно и то же.
                    if (living.getLocation().distanceSquared(center) > 2.25) {
                        living.teleportAsync(center.clone().add(0, 1, 0));
                    }
                    living.setVelocity(new Vector(0, 0, 0));
                }
            });
        }, 1L, 10L);
        fieldTasks.put(id, fieldTask);
    }

    private void startUltCharge(Player p) {
        UUID id = p.getUniqueId();
        long chargeStartedAt = System.currentTimeMillis();
        ultChargeStart.put(id, chargeStartedAt);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 0.5f);
        p.sendMessage("§eУльта заряжается: удар доступен через 2 секунды, урон растёт до 10 HP за 5 секунд. Заряд сбросится через 7 секунд.");
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 30, 0.4, 0.7, 0.4, 0.05);

        p.getScheduler().runDelayed(plugin, task -> {
            Long currentStart = ultChargeStart.get(id);
            if (currentStart != null && currentStart == chargeStartedAt) {
                ultChargeStart.remove(id);
                p.sendMessage("§cЗаряд ульты сброшен: ты не ударил за 7 секунд.");
            }
        }, null, 140L);
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent event) {
        Player player = event.getDamager() instanceof Player damager ? damager : null;
        ItemStack item = player == null ? null : player.getInventory().getItemInMainHand();
        plugin.getErrorLogManager().runItemAction(item, "gravity_mace_hit", player,
                () -> handleHit(event));
    }

    private void handleHit(EntityDamageByEntityEvent event) {
        if (event.isCancelled()) return;
        if (!(event.getDamager() instanceof Player p)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (!isGravityMace(item)) return;

        UUID id = p.getUniqueId();
        Long chargeStartedAt = ultChargeStart.get(id);
        long chargeElapsed = 0;
        boolean chargedUlt = false;
        if (chargeStartedAt != null) {
            chargeElapsed = System.currentTimeMillis() - chargeStartedAt;
            if (chargeElapsed < 2000) {
                event.setCancelled(true);
                return;
            }
            if (chargeElapsed >= 7000) {
                ultChargeStart.remove(id, chargeStartedAt);
            } else {
                ultChargeStart.remove(id, chargeStartedAt);
                chargedUlt = true;
            }
        }

        if (event.getEntity() instanceof Player target) {
            target.getScheduler().run(plugin, task -> {
                if (!target.isOnline() || !target.isBlocking()) return;
                ItemStack shield = target.getInventory().getItemInOffHand();
                if (shield.getType() != Material.SHIELD) return;
                target.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
                Location targetLocation = target.getLocation();
                target.getWorld().playSound(targetLocation, Sound.ITEM_SHIELD_BREAK, 1.0f, 1.0f);
                target.sendMessage("§cВаш щит сломан Гравитационным Молотом!");
                target.getWorld().spawnParticle(Particle.CRIT,
                        targetLocation.add(0, 1, 0), 20, 0.3, 0.3, 0.3, 0.1);
            }, () -> {});
        }

        if (!chargedUlt) return;
        double chargeMillis = Math.min(chargeElapsed, 5000) - 2000;
        double damage = 4.0 + chargeMillis * 2.0 / 1000.0;
        event.setDamage(damage);
        fieldCenter.remove(id);
        activeFieldEnd.remove(id);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.5f);
        Entity hitEntity = event.getEntity();
        hitEntity.getScheduler().run(plugin, task -> {
            if (!hitEntity.isValid()) return;
            Location hitLocation = hitEntity.getLocation();
            hitEntity.getWorld().spawnParticle(Particle.EXPLOSION,
                    hitLocation, 1, 0, 0, 0, 0);
            hitEntity.getWorld().spawnParticle(Particle.SWEEP_ATTACK,
                    hitLocation.add(0, 1, 0), 20, 1, 1, 1, 0.1);
        }, () -> {});

        long now = System.currentTimeMillis();
        if (!p.hasPermission(ADMIN_PERMISSION)) {
            ultCooldownEnd.put(id, now + 30000);
            abilitiesDisabledEnd.put(id, now + 10000);
        }
        p.sendMessage("§eУльта нанесла " + String.format(Locale.ROOT, "%.1f", damage) + " HP урона.");
    }

    @EventHandler
    public void onLeftClick(PlayerInteractEvent event) {
        plugin.getErrorLogManager().runItemAction(event.getItem(), "gravity_mace_left_click",
                event.getPlayer(), () -> handleLeftClick(event));
    }

    private void handleLeftClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_AIR && event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (!isGravityMace(item)) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        boolean isAdmin = p.hasPermission(ADMIN_PERMISSION);

        if (!isAdmin) {
            if (abilitiesDisabledEnd.getOrDefault(id, 0L) > now) return;
            if (dashCooldown.getOrDefault(id, 0L) > now) return;
        }

        int left = dashesLeft.getOrDefault(id, 2);
        if (left <= 0) {
            dashesLeft.put(id, 2);
            if (!isAdmin) dashCooldown.put(id, now + 10000);
            p.sendMessage("§cРывки на перезарядке.");
            return;
        }

        Vector dir = p.getLocation().getDirection().normalize();
        double power = (left == 2) ? 2.0 : 0.8;
        p.setVelocity(dir.multiply(power).setY(0.3));
        dashesLeft.put(id, left - 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_SHOOT, 1.0f, 1.0f);
        p.sendMessage("§eРывок! Осталось: " + (left - 1));

        for (int i = 0; i < 15; i++) {
            p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, p.getLocation().add(0, 1, 0), 1, 0.5, 0.5, 0.5, 0.1);
            p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 1, 0.5, 0.5, 0.5, 0.05);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();

        Long end = activeFieldEnd.get(id);
        if (end == null) return;
        if (end <= now) {
            activeFieldEnd.remove(id);
            fieldCenter.remove(id);
            ScheduledTask task = fieldTasks.remove(id);
            if (task != null) {
                try { task.cancel(); } catch (Throwable ignored) {}
            }
        }
    }
}