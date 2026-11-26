package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class RytiniuPlugin extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {
    private static final String ADMIN_PERMISSION = "rytiniu.admin";
    private static final List<String> ALL_SUBCOMMANDS = List.of("help", "reload");
    private static final List<String> HELP_SUBCOMMAND = List.of("help");
    private static final List<String> RELOAD_SUBCOMMAND = List.of("reload");

    private AdminMenu adminMenu;
    private CraftManager craftManager;
    private final Map<Location, BlockData> savedLightBlocks = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        craftManager = new CraftManager(this);
        adminMenu = new AdminMenu(this, craftManager);

        getServer().getPluginManager().registerEvents(adminMenu, this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new GravityMace(this), this);

        craftManager.registerAll();

        PluginCommand command = getCommand("skyb");
        if (command == null) throw new IllegalStateException("Command 'skyb' is missing from plugin.yml");
        command.setExecutor(this);
        command.setTabCompleter(this);
    }

    @Override
    public void onDisable() {
        if (craftManager != null) craftManager.unregisterAll();
        // На Folia нельзя безопасно трогать блоки в onDisable, поэтому просто чистим мапу.
        savedLightBlocks.clear();
    }

    public CraftManager getCraftManager() { return craftManager; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("help")) {
                sender.sendMessage("§e/skyb §7— открыть админ-панель");
                sender.sendMessage("§e/skyb reload §7— перезагрузить конфигурацию");
                return true;
            }
            if (sub.equals("reload")) {
                if (!sender.hasPermission(ADMIN_PERMISSION)) {
                    sender.sendMessage("§cНедостаточно прав.");
                    return true;
                }
                reloadConfig();
                craftManager.unregisterAll();
                craftManager.registerAll();
                sender.sendMessage("§aКонфигурация Rytiniu перезагружена.");
                return true;
            }
            sender.sendMessage("§cНеизвестная команда. Используйте /skyb help.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Используйте /skyb help. Панель доступна только игроку.");
            return true;
        }
        if (!player.hasPermission(ADMIN_PERMISSION)) {
            player.sendMessage("§cНедостаточно прав.");
            return true;
        }
        adminMenu.openMain(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        boolean mh = "help".startsWith(prefix);
        boolean mr = "reload".startsWith(prefix);
        if (mh && mr) return ALL_SUBCOMMANDS;
        if (mh) return HELP_SUBCOMMAND;
        if (mr) return RELOAD_SUBCOMMAND;
        return List.of();
    }

    // Ограничение урона взрывов
    @EventHandler
    public void onExplosionDamage(EntityDamageEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            if (event.getDamage() > 15.0) event.setDamage(15.0);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        // Бесконечный заряд ветра
        if (meta.getPersistentDataContainer().has(AdminMenu.INFINITE_WIND_CHARGE_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.WIND_CHARGE) > 0) return;
            p.launchProjectile(org.bukkit.entity.WindCharge.class);
            p.setCooldown(Material.WIND_CHARGE, 20);
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WIND_CHARGE_THROW, 0.5f, 0.33f);
            return;
        }

        // Посох Грома
        if (meta.getPersistentDataContainer().has(AdminMenu.THUNDER_STAFF_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.STICK) > 0) return;
            p.setCooldown(Material.STICK, 100);
            Location target = p.getTargetBlock(null, 50).getLocation();
            p.getWorld().strikeLightning(target);
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.0f);
            return;
        }

        // Клинок Огненного Следа
        if (meta.getPersistentDataContainer().has(AdminMenu.FIRE_TRAIL_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            Block targetBlock = p.getTargetBlockExact(5);
            if (targetBlock == null) return;
            Block fireBlock;
            if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getBlockFace() != null) {
                fireBlock = targetBlock.getRelative(event.getBlockFace());
            } else {
                fireBlock = targetBlock;
            }
            if (fireBlock.getType() != Material.AIR) {
                Vector dir = p.getLocation().getDirection().normalize();
                Block next = fireBlock.getRelative(dir.getBlockX(), dir.getBlockY(), dir.getBlockZ());
                if (next.getType() == Material.AIR) fireBlock = next;
                else return;
            }
            fireBlock.setType(Material.FIRE);
            ItemStack handItem = p.getInventory().getItemInMainHand();
            ItemMeta handMeta = handItem.getItemMeta();
            if (handMeta instanceof Damageable damageable) {
                int newDamage = damageable.getDamage() + 1;
                int maxDurability = handItem.getType().getMaxDurability();
                if (newDamage >= maxDurability) {
                    p.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
                    p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
                } else {
                    damageable.setDamage(newDamage);
                    handItem.setItemMeta(handMeta);
                    p.getInventory().setItemInMainHand(handItem);
                }
            }
            p.getWorld().playSound(p.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, 1.0f, 1.0f);
            return;
        }

        // Паутина Теней
        if (meta.getPersistentDataContainer().has(AdminMenu.SHADOW_WEB_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.COBWEB) > 0) return;
            p.setCooldown(Material.COBWEB, 200);
            for (Entity e : p.getWorld().getNearbyEntities(p.getLocation(), 5, 5, 5)) {
                if (e instanceof LivingEntity le && !e.equals(p)) {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 3));
                    le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20, 0));
                }
            }
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_SPIDER_AMBIENT, 1.0f, 0.5f);
            return;
        }

        // Посох Прилива
        if (meta.getPersistentDataContainer().has(AdminMenu.TIDE_STAFF_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.PRISMARINE_SHARD) > 0) return;
            p.setCooldown(Material.PRISMARINE_SHARD, 160);
            for (Entity e : p.getWorld().getNearbyEntities(p.getLocation(), 5, 5, 5)) {
                if (e instanceof LivingEntity le && !e.equals(p)) {
                    Vector away = le.getLocation().toVector().subtract(p.getLocation().toVector()).normalize().multiply(1.5).setY(0.5);
                    le.setVelocity(away);
                    le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
                }
            }
            p.getWorld().playSound(p.getLocation(), Sound.ITEM_BUCKET_EMPTY, 1.0f, 0.5f);
            return;
        }

        // Свиток Вихря
        if (meta.getPersistentDataContainer().has(AdminMenu.VORTEX_SCROLL_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.PAPER) > 0) return;
            p.setCooldown(Material.PAPER, 200);
            Vector dir = p.getLocation().getDirection().normalize();
            Location dest = p.getLocation().clone().add(dir.multiply(10));
            if (dest.getBlock().getType() == Material.AIR && dest.clone().add(0, 1, 0).getBlock().getType() == Material.AIR) {
                p.teleportAsync(dest);
                p.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
                else p.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            }
            return;
        }

        // Сфера Тьмы — RegionScheduler для возврата света
        if (meta.getPersistentDataContainer().has(AdminMenu.DARK_ORB_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.ENDER_EYE) > 0) return;
            p.setCooldown(Material.ENDER_EYE, 600);
            Location center = p.getLocation();
            List<Location> toRestore = new ArrayList<>();
            for (int x = -10; x <= 10; x++) {
                for (int y = -10; y <= 10; y++) {
                    for (int z = -10; z <= 10; z++) {
                        Block b = center.clone().add(x, y, z).getBlock();
                        if (b.getType() == Material.TORCH || b.getType() == Material.WALL_TORCH
                                || b.getType() == Material.LANTERN || b.getType() == Material.SOUL_LANTERN
                                || b.getType() == Material.CANDLE || b.getType() == Material.CAMPFIRE
                                || b.getType() == Material.SEA_LANTERN || b.getType() == Material.GLOWSTONE
                                || b.getType() == Material.SHROOMLIGHT || b.getType() == Material.JACK_O_LANTERN
                                || b.getType() == Material.REDSTONE_LAMP) {
                            savedLightBlocks.put(b.getLocation(), b.getBlockData());
                            b.setType(Material.AIR);
                            toRestore.add(b.getLocation());
                        }
                    }
                }
            }
            p.getWorld().playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.5f);
            getServer().getRegionScheduler().runDelayed(this, center, task -> {
                for (Location loc : toRestore) {
                    BlockData data = savedLightBlocks.remove(loc);
                    if (data != null) loc.getBlock().setBlockData(data);
                }
            }, 100L);
            return;
        }

        // Семя Жизни — RegionScheduler для роста культур
        if (meta.getPersistentDataContainer().has(AdminMenu.LIFE_SEED_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (p.getCooldown(Material.WHEAT_SEEDS) > 0) return;
            p.setCooldown(Material.WHEAT_SEEDS, 100);
            Location center = p.getLocation();
            getServer().getRegionScheduler().run(this, center, task -> {
                int grown = 0;
                for (int x = -20; x <= 20; x++) {
                    for (int y = -5; y <= 5; y++) {
                        for (int z = -20; z <= 20; z++) {
                            Block b = center.clone().add(x, y, z).getBlock();
                            if (b.getBlockData() instanceof Ageable ageable) {
                                if (ageable.getAge() < ageable.getMaximumAge()) {
                                    ageable.setAge(ageable.getMaximumAge());
                                    b.setBlockData(ageable);
                                    grown++;
                                }
                            }
                        }
                    }
                }
                if (p.isOnline()) p.sendMessage("§aВыращено культур: " + grown);
            });
            p.getWorld().playSound(center, Sound.BLOCK_GRASS_BREAK, 1.0f, 1.0f);
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
            else p.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            return;
        }
    }

    // Клинок Вихря
    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.WIND_BLADE_KEY, PersistentDataType.BYTE)) return;
        if (p.hasCooldown(item.getType())) return;
        if (event.getEntity() instanceof LivingEntity target) {
            p.setCooldown(item.getType(), 300);
            Vector dir = p.getLocation().getDirection().normalize();
            target.setVelocity(dir.multiply(1.5).setY(0.5));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
        }
    }

    // Вихревой Молот
    @EventHandler
    public void onEntityDamageVortexMace(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.VORTEX_MACE_KEY, PersistentDataType.BYTE)) return;
        if (p.getFallDistance() < 3.0f) return;
        if (event.getEntity() instanceof LivingEntity target) {
            Location center = target.getLocation();
            for (Entity e : center.getWorld().getNearbyEntities(center, 5, 5, 5)) {
                if (e instanceof LivingEntity le && !e.equals(p) && !e.equals(target)) {
                    Vector pull = center.toVector().subtract(le.getLocation().toVector()).normalize().multiply(1.2).setY(0.3);
                    le.setVelocity(pull);
                }
            }
            p.getWorld().playSound(center, Sound.ITEM_MACE_SMASH_AIR, 1.0f, 1.0f);
        }
    }

    // КД на трезубец
    @EventHandler
    public void onTridentUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.TRIDENT) return;
        Player p = event.getPlayer();
        if (p.getCooldown(Material.TRIDENT) > 0) {
            event.setCancelled(true);
            return;
        }
        p.setCooldown(Material.TRIDENT, 60);
    }

    // КД на булаву
    @EventHandler
    public void onMaceDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (item.getType() != Material.MACE) return;
        if (p.getCooldown(Material.MACE) > 0) {
            event.setCancelled(true);
            return;
        }
        p.setCooldown(Material.MACE, 100);
    }

    // Щит Небес
    @EventHandler
    public void onEntityDamageFall(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        ItemStack offHand = p.getInventory().getItemInOffHand();
        ItemMeta meta = offHand.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.SKY_SHIELD_KEY, PersistentDataType.BYTE)) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL) event.setCancelled(true);
    }

    // Ветряной шаг
    @EventHandler
    public void onEntityDamageWindStep(EntityDamageEvent event) {
        if (!getConfig().getBoolean("enchantments.wind_step", true)) return;
        if (!(event.getEntity() instanceof Player p)) return;
        ItemStack boots = p.getInventory().getBoots();
        if (boots == null) return;
        ItemMeta meta = boots.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.WIND_STEP_KEY, PersistentDataType.BYTE)) return;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 2));
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
    }

    // Паучье Чутьё
    @EventHandler
    public void onEntityDamageSpiderSense(EntityDamageByEntityEvent event) {
        if (!getConfig().getBoolean("enchantments.spider_sense", true)) return;
        if (!(event.getEntity() instanceof Player p)) return;
        ItemStack helmet = p.getInventory().getHelmet();
        if (helmet == null) return;
        ItemMeta meta = helmet.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(AdminMenu.SPIDER_SENSE_KEY, PersistentDataType.BYTE)) return;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0));
        Entity damager = event.getDamager();
        if (damager instanceof LivingEntity attacker) {
            attacker.setGlowing(true);
            // На Folia планировщик привязан к сущности
            attacker.getScheduler().runDelayed(this, task -> {
                if (attacker.isValid()) attacker.setGlowing(false);
            }, null, 100L);
        }
    }
}