package ru.rytiniu;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class GravityMace implements Listener {
    private final JavaPlugin plugin;

    private final Map<UUID, Long> fieldCooldown = new HashMap<>();
    private final Map<UUID, Long> activeFieldEnd = new HashMap<>();
    private final Map<UUID, Location> fieldCenter = new HashMap<>();
    private final Map<UUID, Integer> dashesLeft = new HashMap<>();
    private final Map<UUID, Long> dashCooldown = new HashMap<>();

    private final Map<UUID, Boolean> chargingUlt = new HashMap<>();
    private final Map<UUID, Boolean> ultActive = new HashMap<>();
    private final Map<UUID, Long> ultCooldownEnd = new HashMap<>();
    private final Map<UUID, Long> abilitiesDisabledEnd = new HashMap<>();

    public GravityMace(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isGravityMace(ItemStack item) {
        if (item == null || item.getType() != Material.MACE) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(AdminMenu.GRAVITY_MACE_KEY, PersistentDataType.BYTE);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (!isGravityMace(item)) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        event.setCancelled(true);

        long now = System.currentTimeMillis();

        if (chargingUlt.getOrDefault(id, false)) return;
        if (abilitiesDisabledEnd.getOrDefault(id, 0L) > now) {
            p.sendMessage("§cСпособности молота временно недоступны.");
            return;
        }
        if (ultCooldownEnd.getOrDefault(id, 0L) > now) {
            p.sendMessage("§cУльта на перезарядке.");
            return;
        }

        if (p.isSneaking()) {
            startUltCharge(p);
            return;
        }

        if (fieldCooldown.getOrDefault(id, 0L) > now) {
            p.sendMessage("§cГравитационное поле на перезарядке.");
            return;
        }
        castGravityField(p);
    }

    private void castGravityField(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Location center = p.getLocation().clone().add(0, 3, 0);
        fieldCenter.put(id, center);
        activeFieldEnd.put(id, now + 5000);
        fieldCooldown.put(id, now + 15000);
        p.getWorld().playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.5f);
        
        // Используем RegionScheduler для поднятия сущностей, так как это влияние на локацию
        plugin.getServer().getRegionScheduler().run(plugin, center, task -> {
            for (Entity e : center.getWorld().getNearbyEntities(center, 10, 10, 10)) {
                if (e instanceof LivingEntity le && !e.equals(p)) {
                    le.teleportAsync(le.getLocation().clone().add(0, 3, 0));
                }
            }
        });
    }

    private void startUltCharge(Player p) {
        UUID id = p.getUniqueId();
        chargingUlt.put(id, true);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 0.5f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 3));
        if (!p.isOnGround()) p.setGravity(false);

        // EntityScheduler для игрока
        p.getScheduler().runDelayed(plugin, task -> {
            if (!chargingUlt.getOrDefault(id, false)) return;
            chargingUlt.put(id, false);
            p.setGravity(true);
            activateUlt(p);
        }, null, 40L);
    }

    private void activateUlt(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        ultActive.put(id, true);
        ultCooldownEnd.put(id, now + 30000);
        fieldCenter.remove(id);
        activeFieldEnd.remove(id);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.5f);
        if (!p.isOnGround()) p.setVelocity(p.getVelocity().setY(-3.0));

        p.getScheduler().runDelayed(plugin, task -> {
            ultActive.put(id, false);
            p.sendMessage("§eУльта закончилась. Способности молота временно недоступны.");
            abilitiesDisabledEnd.put(id, System.currentTimeMillis() + 10000);
            
            p.getScheduler().runDelayed(plugin, task2 -> {
                p.sendMessage("§aСпособности молота снова доступны.");
            }, null, 200L);
        }, null, 100L);
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (!isGravityMace(item)) return;

        UUID id = p.getUniqueId();

        if (event.getEntity() instanceof Player target && target.isBlocking()) {
            target.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
            target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 1.0f);
            target.sendMessage("§cВаш щит сломан Гравитационным Молотом!");
            event.setCancelled(false);
        }

        if (ultActive.getOrDefault(id, false)) {
            double base = event.getDamage();
            double fallVel = Math.abs(p.getVelocity().getY());
            double fallDist = p.getFallDistance();
            double finalDamage = (base * 3) * Math.max(fallVel, 1.0) * Math.max(fallDist, 1.0);
            event.setDamage(Math.min(finalDamage, 40.0));
            if (event.getEntity() instanceof LivingEntity le && le.getHealth() - finalDamage <= 0) {
                le.setHealth(0);
                ItemStack off = le.getEquipment() != null ? le.getEquipment().getItemInOffHand() : null;
                if (off != null && off.getType() == Material.TOTEM_OF_UNDYING) {
                    le.getEquipment().setItemInOffHand(new ItemStack(Material.AIR));
                }
            }
        }
    }

    @EventHandler
    public void onLeftClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_AIR && event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (!isGravityMace(item)) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();

        if (abilitiesDisabledEnd.getOrDefault(id, 0L) > now) return;
        if (dashCooldown.getOrDefault(id, 0L) > now) return;

        int left = dashesLeft.getOrDefault(id, 2);
        if (left <= 0) {
            dashesLeft.put(id, 2);
            dashCooldown.put(id, now + 10000);
            p.sendMessage("§cРывки на перезарядке.");
            return;
        }

        Vector dir = p.getLocation().getDirection().normalize();
        double power = (left == 2) ? 2.0 : 0.8;
        p.setVelocity(dir.multiply(power).setY(0.3));
        dashesLeft.put(id, left - 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_SHOOT, 1.0f, 1.0f);
        p.sendMessage("§eРывок! Осталось: " + (left - 1));
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();

        if (chargingUlt.getOrDefault(id, false)) {
            if (event.getFrom().getY() != event.getTo().getY()) {
                Location to = event.getFrom();
                to.setYaw(event.getTo().getYaw());
                to.setPitch(event.getTo().getPitch());
                event.setTo(to);
            }
            return;
        }

        Long end = activeFieldEnd.get(id);
        if (end != null && end > now) {
            Location center = fieldCenter.get(id);
            if (center == null) return;
            // На Folia нельзя телепортировать сущности из чужого потока. 
            // Поэтому используем RegionScheduler на локации центра для фиксации.
            plugin.getServer().getRegionScheduler().run(plugin, center, task -> {
                for (Entity e : center.getWorld().getNearbyEntities(center, 5, 5, 5)) {
                    if (e instanceof LivingEntity le && !e.equals(p)) {
                        if (le.getLocation().distance(center) < 5) {
                            le.teleportAsync(center.clone().add(0, 1, 0));
                            le.setVelocity(new Vector(0, 0, 0));
                        }
                    }
                }
            });
        }
    }
}