package ru.rytiniu;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.UUID;

public final class ConsumableItemListener implements Listener {
    private final RytiniuPlugin plugin;

    public ConsumableItemListener(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    private int cd(String id, int fallback) {
        int value = plugin.getItemSettingsManager().cooldown(id);
        return value > 0 ? value : fallback;
    }

    private boolean disabled(String id) {
        return !plugin.getItemSettingsManager().enabled(id);
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        plugin.getErrorLogManager().runItemAction(event.getItem(), "right_click",
                event.getPlayer(), () -> handlePlayerInteract(event));
    }

    private void handlePlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        Player player = event.getPlayer();
        boolean isAdmin = player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION);
        boolean isOffHand = event.getHand() == EquipmentSlot.OFF_HAND;

        if (meta.getPersistentDataContainer().has(AdminMenu.MULTITOOL_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            int mode = meta.getPersistentDataContainer().getOrDefault(
                    new NamespacedKey(plugin, "multitool_mode"), PersistentDataType.INTEGER, 0);
            if (player.isSneaking()) {
                if (mode == 0) player.openWorkbench(null, true);
                else if (mode == 1) player.openSmithingTable(null, true);
                else if (mode == 2) player.openInventory(org.bukkit.Bukkit.createInventory(player, InventoryType.BREWING));
            } else {
                mode = (mode + 1) % 3;
                meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "multitool_mode"), PersistentDataType.INTEGER, mode);
                item.setItemMeta(meta);
                String[] names = {"Верстак", "Кузница", "Пивоварня"};
                player.sendMessage("§eРежим: §b" + names[mode]);
            }
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.BERSERKER_HEART_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("berserker_heart")) { player.sendMessage("§cПредмет отключён."); return; }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "berserker_heart", cd("berserker_heart", 900))) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "berserker_heart"));
                return;
            }
            player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1));
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 0.8f);
            player.getWorld().spawnParticle(Particle.FLAME, player.getLocation().add(0, 1, 0), 35, 0.5, 0.7, 0.5, 0.05);
            player.sendMessage("§cСердце Берсерка пробудилось! Сила II и Скорость II на 8 секунд.");
            player.getScheduler().runDelayed(plugin, task -> {
                if (!player.isOnline()) return;
                player.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 80, 0));
                player.sendMessage("§7Энергия сердца иссякла: Слабость на 4 секунды.");
            }, null, 160L);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.PHOENIX_FEATHER_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("phoenix_feather")) { player.sendMessage("§cПредмет отключён."); return; }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "phoenix_feather", cd("phoenix_feather", 600))) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "phoenix_feather"));
                return;
            }
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) player.setHealth(Math.min(maxHealth.getValue(), player.getHealth() + 4.0));
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 600, 1));
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1.0f, 1.2f);
            player.getWorld().spawnParticle(Particle.FLAME, player.getLocation().add(0, 1, 0), 35, 0.5, 0.8, 0.5, 0.08);
            LocationSafety.consumeItem(player, item, isOffHand);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.AURORA_TOTEM_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("aurora_totem")) { player.sendMessage("§cПредмет отключён."); return; }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "aurora_totem", cd("aurora_totem", 800))) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "aurora_totem"));
                return;
            }
            player.clearActivePotionEffects();
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 600, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 1));
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.3f);
            player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 45, 0.6, 0.8, 0.6, 0.12);
            LocationSafety.consumeItem(player, item, isOffHand);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.BOTTLE_OF_WIND_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("bottle_of_wind")) { player.sendMessage("§cПредмет отключён."); return; }
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 15 * 20, 1, false, true));
            player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 15 * 20, 1, false, true));
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_BOTTLE_EMPTY, 1.0f, 1.0f);
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 20, 0.3, 0.3, 0.3, 0.1);
            LocationSafety.consumeItem(player, item, isOffHand);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.LIFE_TOTEM_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("life_totem")) { player.sendMessage("§cПредмет отключён."); return; }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "life_totem", cd("life_totem", 600))) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "life_totem"));
                return;
            }
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) player.setHealth(Math.min(maxHealth.getValue(), player.getHealth() + 8.0));
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
            player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 30, 0.5, 0.7, 0.5, 0.1);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.HUNTER_EYE_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("hunter_eye")) { player.sendMessage("§cПредмет отключён."); return; }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "hunter_eye", cd("hunter_eye", 400))) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "hunter_eye"));
                return;
            }
            Location center = player.getLocation();
            UUID playerId = player.getUniqueId();
            FoliaEntityTasks.forNearbyEntities(plugin, player.getWorld(), center, 12, 12, 12,
                    entity -> {
                if (entity instanceof LivingEntity target
                        && !entity.getUniqueId().equals(playerId)) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0));
                }
            });
            player.getWorld().playSound(center, Sound.ITEM_SPYGLASS_USE, 1.0f, 1.2f);
            player.getWorld().spawnParticle(Particle.END_ROD, center.clone().add(0, 1, 0), 20, 0.5, 0.5, 0.5, 0.05);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.INFINITE_WIND_CHARGE_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (disabled("wind_charge")) { player.sendMessage("§cПредмет отключён."); return; }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "wind_charge", cd("wind_charge", 20))) return;
            player.launchProjectile(org.bukkit.entity.WindCharge.class);
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WIND_CHARGE_THROW, 0.5f, 0.33f);
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 20, 0.3, 0.3, 0.3, 0.05);
            player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, player.getLocation().add(0, 1, 0), 5, 0.2, 0.2, 0.2, 0.1);
        }
    }
}