package ru.rytiniu;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class CombatItemListener implements Listener {
    private final RytiniuPlugin plugin;

    public CombatItemListener(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onExplosionDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            if (event.getDamage() > 15.0) event.setDamage(15.0);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        Player attacker = event.getDamager() instanceof Player player ? player : null;
        ItemStack weapon = attacker == null ? null : attacker.getInventory().getItemInMainHand();
        plugin.getErrorLogManager().runItemAction(weapon, "melee_damage", attacker,
                () -> handleEntityDamage(event));
    }

    private void handleEntityDamage(EntityDamageByEntityEvent event) {
        if (event.isCancelled()) return;
        if (event.getEntity() instanceof Player victim && event.getDamage() > 0) {
            UUID victimId = victim.getUniqueId();
            FateLinkManager fateLinks = plugin.getFateLinkManager();
            if (fateLinks.isApplyingSplitDamage(victimId)) return;
            FateLink link = fateLinks.linkOf(victimId);
            if (link != null) {
                UUID otherId = link.other(victimId);
                if (otherId != null && fateLinks.isInSameWorld(otherId, victim.getWorld().getUID())) {
                    double half = event.getDamage() / 2.0;
                    event.setDamage(half);
                    fateLinks.applySplitDamage(otherId, half);
                }
            }
        }

        if (event.getDamager() instanceof Player player) {
            ItemStack item = player.getInventory().getItemInMainHand();
            ItemMeta meta = item.getItemMeta();
            if (meta != null && meta.getPersistentDataContainer().has(AdminMenu.WIND_BLADE_KEY, PersistentDataType.BYTE)) {
                boolean isAdmin = player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION);
                if (isAdmin || plugin.getCooldownManager().tryUse(player, "wind_blade", 300)) {
                    if (event.getEntity() instanceof LivingEntity target) {
                        Vector direction = player.getLocation().getDirection().normalize();
                        Vector knockback = direction.multiply(1.5).setY(0.5);
                        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
                        target.getScheduler().run(plugin, task -> {
                            if (!target.isValid() || target.isDead()) return;
                            target.setVelocity(knockback);
                            Location targetLocation = target.getLocation().add(0, 1, 0);
                            target.getWorld().spawnParticle(Particle.SWEEP_ATTACK,
                                    targetLocation, 10, 0.5, 0.5, 0.5, 0.1);
                            target.getWorld().spawnParticle(Particle.CRIT,
                                    targetLocation, 15, 0.3, 0.3, 0.3, 0.1);
                        }, () -> {});
                    }
                }
            }
        }
    }

    @EventHandler
    public void onDevourerBladeHit(EntityDamageByEntityEvent event) {
        Player player = event.getDamager() instanceof Player damager ? damager : null;
        ItemStack item = player == null ? null : player.getInventory().getItemInMainHand();
        plugin.getErrorLogManager().runItemAction(item, "devourer_blade_hit", player,
                () -> handleDevourerBladeHit(event));
    }

    private void handleDevourerBladeHit(EntityDamageByEntityEvent event) {
        if (event.isCancelled() || !(event.getDamager() instanceof Player player)) return;
        if (!(event.getEntity() instanceof LivingEntity) || event.getDamage() <= 0) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.DEVOURER_BLADE_KEY, PersistentDataType.BYTE)) return;
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null || player.getHealth() >= maxHealth.getValue()) return;
        boolean isAdmin = player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION);
        if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "devourer_blade", 60)) return;
        player.setHealth(Math.min(maxHealth.getValue(), player.getHealth() + 2.0));
        player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1, 0), 4, 0.3, 0.4, 0.3, 0.02);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
    }

    @EventHandler
    public void onEntityDamageVortexMace(EntityDamageByEntityEvent event) {
        Player player = event.getDamager() instanceof Player damager ? damager : null;
        ItemStack item = player == null ? null : player.getInventory().getItemInMainHand();
        plugin.getErrorLogManager().runItemAction(item, "vortex_mace_hit", player,
                () -> handleVortexMaceHit(event));
    }

    private void handleVortexMaceHit(EntityDamageByEntityEvent event) {
        if (event.isCancelled() || !(event.getDamager() instanceof Player player)) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.VORTEX_MACE_KEY, PersistentDataType.BYTE)) return;
        if (player.getFallDistance() < 3.0f) return;
        if (event.getEntity() instanceof LivingEntity target) {
            Location center = target.getLocation();
            UUID attackerId = player.getUniqueId();
            UUID targetId = target.getUniqueId();
            FoliaEntityTasks.forNearbyEntities(plugin, center.getWorld(), center, 5, 5, 5,
                    entity -> {
                if (entity instanceof LivingEntity living
                        && !entity.getUniqueId().equals(attackerId)
                        && !entity.getUniqueId().equals(targetId)) {
                    Vector pull = center.toVector().subtract(living.getLocation().toVector())
                            .normalize().multiply(1.2).setY(0.3);
                    living.setVelocity(pull);
                }
            });
            org.bukkit.World world = center.getWorld();
            if (world != null) {
                plugin.getServer().getRegionScheduler().run(plugin, center, task -> {
                    world.playSound(center, Sound.ITEM_MACE_SMASH_AIR, 1.0f, 1.0f);
                    world.spawnParticle(Particle.CLOUD, center, 30, 2, 1, 2, 0.1);
                    world.spawnParticle(Particle.SWEEP_ATTACK, center, 15, 2, 1, 2, 0.1);
                });
            }
        }
    }

    @EventHandler
    public void onMaceDamage(EntityDamageByEntityEvent event) {
        Player player = event.getDamager() instanceof Player damager ? damager : null;
        ItemStack item = player == null ? null : player.getInventory().getItemInMainHand();
        plugin.getErrorLogManager().runItemAction(item, "mace_damage", player,
                () -> handleMaceDamage(event));
    }

    private void handleMaceDamage(EntityDamageByEntityEvent event) {
        if (event.isCancelled() || !(event.getDamager() instanceof Player player)) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType() != Material.MACE) return;
        ItemMeta meta = item.getItemMeta();
        if (meta != null && (meta.getPersistentDataContainer().has(AdminMenu.VORTEX_MACE_KEY, PersistentDataType.BYTE)
                || meta.getPersistentDataContainer().has(AdminMenu.GRAVITY_MACE_KEY, PersistentDataType.BYTE))) return;
        boolean isAdmin = player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION);
        if (!isAdmin && player.getCooldown(Material.MACE) > 0) {
            event.setCancelled(true);
            return;
        }
        if (!isAdmin) player.setCooldown(Material.MACE, 100);
    }

    @EventHandler
    public void onEntityDamageFall(EntityDamageEvent event) {
        Player player = event.getEntity() instanceof Player victim ? victim : null;
        ItemStack shield = player == null ? null : player.getInventory().getItemInOffHand();
        plugin.getErrorLogManager().runItemAction(shield, "fall_damage", player,
                () -> handleFallDamage(event));
    }

    private void handleFallDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        ItemStack offHand = player.getInventory().getItemInOffHand();
        if (offHand.getType() != Material.SHIELD) return;
        ItemMeta meta = offHand.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.SKY_SHIELD_KEY, PersistentDataType.BYTE)) return;
        if (meta instanceof Damageable damageable && damageable.getDamage() >= offHand.getType().getMaxDurability()) return;
        event.setCancelled(true);
    }

    @EventHandler
    public void onEntityDamageWindStep(EntityDamageEvent event) {
        Player player = event.getEntity() instanceof Player victim ? victim : null;
        ItemStack boots = player == null ? null : player.getInventory().getBoots();
        plugin.getErrorLogManager().runItemAction(boots, "wind_step_damage",
                player, () -> handleWindStepDamage(event));
    }

    private void handleWindStepDamage(EntityDamageEvent event) {
        if (!plugin.getConfig().getBoolean("enchantments.wind_step", true)) return;
        if (!(event.getEntity() instanceof Player player)) return;
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
                && cause != EntityDamageEvent.DamageCause.PROJECTILE) return;
        ItemStack boots = player.getInventory().getBoots();
        if (boots == null) return;
        ItemMeta meta = boots.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.WIND_STEP_KEY, PersistentDataType.BYTE)) return;
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 2));
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 20, 0.5, 0.5, 0.5, 0.05);
    }

    @EventHandler
    public void onEntityDamageSpiderSense(EntityDamageByEntityEvent event) {
        Player player = event.getEntity() instanceof Player victim ? victim : null;
        ItemStack helmet = player == null ? null : player.getInventory().getHelmet();
        plugin.getErrorLogManager().runItemAction(helmet, "spider_sense_damage",
                player, () -> handleSpiderSenseDamage(event));
    }

    private void handleSpiderSenseDamage(EntityDamageByEntityEvent event) {
        if (event.isCancelled() || !plugin.getConfig().getBoolean("enchantments.spider_sense", true)) return;
        if (!(event.getEntity() instanceof Player player)) return;
        ItemStack helmet = player.getInventory().getHelmet();
        if (helmet == null) return;
        ItemMeta meta = helmet.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.SPIDER_SENSE_KEY, PersistentDataType.BYTE)) return;
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0));
        if (event.getDamager() instanceof LivingEntity attacker) {
            attacker.setGlowing(true);
            attacker.getScheduler().runDelayed(plugin, task -> {
                if (attacker.isValid()) attacker.setGlowing(false);
            }, null, 100L);
            player.getWorld().spawnParticle(Particle.WITCH, player.getLocation().add(0, 1.5, 0), 15, 0.3, 0.3, 0.3, 0.05);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        plugin.getFateLinkManager().handleDeath(event.getEntity());
    }

}
