package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class ActiveItemListener implements Listener {
    private final RytiniuPlugin plugin;
    private final WorldEffectManager worldEffects;

    public ActiveItemListener(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.worldEffects = new WorldEffectManager(plugin);
    }

    WorldEffectManager getWorldEffects() {
        return worldEffects;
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

        if (meta.getPersistentDataContainer().has(AdminMenu.SINGULARITY_ORB_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "singularity_orb", 400)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "singularity_orb"));
                return;
            }
            Entity aimed = player.getTargetEntity(14);
            if (aimed instanceof LivingEntity living && !aimed.equals(player)) {
                living.getScheduler().run(plugin,
                        task -> applySingularity(living.getLocation(), player.getUniqueId()),
                        () -> {});
                return;
            }
            RayTraceResult ray = player.rayTraceBlocks(14);
            Location center = ray != null && ray.getHitPosition() != null
                    ? ray.getHitPosition().toLocation(player.getWorld())
                    : player.getEyeLocation().add(player.getLocation().getDirection().multiply(14));
            applySingularity(center, player.getUniqueId());
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.RIFT_SIGIL_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().isReady(player, "rift_sigil")) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "rift_sigil"));
                return;
            }
            Entity aimed = player.getTargetEntity(20);
            if (!(aimed instanceof Player target) || target.equals(player)) {
                player.sendMessage("§cНаведись на игрока в радиусе 20 блоков.");
                return;
            }
            target.getScheduler().run(plugin, targetTask -> {
                if (!target.isOnline()) return;
                Location targetLocation = target.getLocation();
                Vector direction = targetLocation.getDirection().setY(0);
                if (direction.lengthSquared() < 1.0E-6) direction = new Vector(0, 0, 1);
                else direction.normalize();
                Location destination = targetLocation.clone()
                        .subtract(direction.multiply(1.5));
                destination.setYaw(targetLocation.getYaw() + 180);
                LocationSafety.isSafeStanding(plugin, destination, safe -> {
                    if (!safe) {
                        player.getScheduler().run(plugin, task ->
                                player.sendMessage("§cЗа целью нет безопасного места для телепорта."),
                                () -> {});
                        return;
                    }
                    player.teleportAsync(destination, PlayerTeleportEvent.TeleportCause.PLUGIN)
                            .thenAccept(success -> player.getScheduler().run(plugin, task -> {
                                if (!player.isOnline()) return;
                                if (!success) {
                                    player.sendMessage("§cТелепорт отменён.");
                                    return;
                                }
                                if (!isAdmin) {
                                    plugin.getCooldownManager().set(player, "rift_sigil", 600);
                                }
                                player.getWorld().playSound(destination,
                                        Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
                                player.getWorld().spawnParticle(Particle.PORTAL,
                                        destination, 35, 0.5, 0.8, 0.5, 0.1);
                                player.sendMessage("§dТы прошёл сквозь разлом.");
                            }, null));
                });
            }, () -> {});
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.WIND_POWDER_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            boolean targetInOffHand = !isOffHand;
            ItemStack targetItem = targetInOffHand
                    ? player.getInventory().getItemInOffHand()
                    : player.getInventory().getItemInMainHand();
            if (targetItem.getType() == Material.AIR) {
                player.sendMessage("§cВозьмите предмет для улучшения в другую руку!");
                return;
            }
            ItemMeta targetMeta = targetItem.getItemMeta();
            if (targetMeta == null || !targetMeta.hasEnchants()) {
                player.sendMessage("§cНа этом предмете нет зачарований.");
                return;
            }
            player.openInventory(new WindPowderMenu(player, targetItem, targetInOffHand).getInventory());
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.FIRE_TRAIL_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!plugin.getConfig().getBoolean("enchantments.fire_trail", true)) {
                player.sendMessage("§cЗачарование «Огненный след» отключено.");
                return;
            }
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "fire_trail", 40)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "fire_trail"));
                return;
            }
            Block target = player.getTargetBlockExact(5);
            if (target == null) {
                player.sendMessage("§cСлишком далеко.");
                return;
            }
            Location fireLocation = target.getRelative(BlockFace.UP).getLocation();
            World fireWorld = fireLocation.getWorld();
            if (fireWorld == null) return;
            plugin.getServer().getRegionScheduler().run(plugin, fireLocation, task -> {
                Block above = fireWorld.getBlockAt(fireLocation);
                if (!above.getType().isAir()) {
                    player.getScheduler().run(plugin, playerTask ->
                            player.sendMessage("§cНет места для огня."), () -> {});
                    return;
                }
                above.setType(Material.FIRE);
                fireWorld.playSound(fireLocation, Sound.ITEM_FLINTANDSTEEL_USE, 1f, 1f);
                fireWorld.spawnParticle(Particle.FLAME,
                        fireLocation.clone().add(0.5, 0.5, 0.5), 10, 0.2, 0.2, 0.2, 0.02);
            });
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.WIND_BURST_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().isReady(player, "wind_burst")) {
                player.sendMessage("§cПорыв Ветра на КД: §f" + plugin.getCooldownManager().formatRemaining(player, "wind_burst"));
                return;
            }
            Location start = player.getLocation();
            Location destination = null;
            for (double y = 15.0; y >= 0.1; y -= 0.1) {
                Location check = start.clone().add(0, y, 0);
                if (LocationSafety.isFreeSpace(player, check)) {
                    destination = check;
                    break;
                }
            }
            if (destination == null) {
                player.sendMessage("§cНад тобой нет свободного места для телепорта.");
                return;
            }
            Location finalDestination = destination;
            player.teleportAsync(finalDestination, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success ->
                    player.getScheduler().run(plugin, task -> {
                        if (!player.isOnline()) return;
                        if (success) {
                            if (!isAdmin) plugin.getCooldownManager().set(player, "wind_burst", 200);
                            player.getWorld().playSound(start, Sound.ENTITY_BREEZE_WIND_BURST, 1.0f, 1.0f);
                            player.getWorld().spawnParticle(Particle.CLOUD, start, 40, 0.5, 0.5, 0.5, 0.2);
                            player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, finalDestination, 10, 0.5, 0.5, 0.5, 0.1);
                            LocationSafety.consumeItem(player, item, isOffHand);
                        } else {
                            player.sendMessage("§cТелепорт отменён.");
                        }
                    }, null));
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.FROST_ORB_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "frost_orb", 300)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "frost_orb"));
                return;
            }
            Location center = player.getLocation();
            UUID playerId = player.getUniqueId();
            FoliaEntityTasks.forNearbyEntities(plugin, player.getWorld(), center, 6, 6, 6,
                    entity -> {
                if (entity instanceof LivingEntity target && !entity.getUniqueId().equals(playerId)) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 0));
                }
            });
            player.getWorld().playSound(center, Sound.BLOCK_GLASS_BREAK, 1.0f, 0.7f);
            player.getWorld().spawnParticle(Particle.SNOWFLAKE, center.clone().add(0, 1, 0), 50, 3, 2, 3, 0.05);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.FATE_LINK_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (player.isSneaking()) {
                FateLink link = plugin.getFateLinkManager().linkOf(player);
                if (link == null) {
                    player.sendMessage("§7У тебя нет активной связи.");
                    return;
                }
                if (!isAdmin && !plugin.getCooldownManager().tryUse(player, FateLinkManager.COOLDOWN_ID, FateLinkManager.BREAK_COOLDOWN_TICKS)) {
                    player.sendMessage("§cРазрыв связи на КД: §f" + plugin.getCooldownManager().formatRemaining(player, FateLinkManager.COOLDOWN_ID));
                    return;
                }
                plugin.getFateLinkManager().breakLink(player, true);
                return;
            }
            Entity target = player.getTargetEntity(25);
            if (!(target instanceof Player other)) {
                player.sendMessage("§cНаведись на игрока (до 25 блоков).");
                return;
            }
            plugin.getFateLinkManager().tryCreate(player, other, false);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.FATE_LASSO_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (player.isSneaking()) {
                FateLink link = plugin.getFateLinkManager().linkOf(player);
                if (link == null) {
                    player.sendMessage("§7У тебя нет активной связи.");
                    return;
                }
                plugin.getFateLinkManager().breakLink(player, true);
                return;
            }
            Entity target = player.getTargetEntity(25);
            if (!(target instanceof Player other)) {
                player.sendMessage("§cНаведись на игрока (до 25 блоков).");
                return;
            }
            plugin.getFateLinkManager().tryCreate(player, other, true);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.STAR_DASH_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().isReady(player, "star_dash")) {
                player.sendMessage("§cЗвёздный рывок на КД: §f" + plugin.getCooldownManager().formatRemaining(player, "star_dash"));
                return;
            }
            Location start = player.getLocation();
            Vector direction = start.getDirection().normalize();
            List<Location> candidates = new ArrayList<>();
            for (double distance = 8.0; distance >= 0.5; distance -= 0.25) {
                Location candidate = start.clone().add(direction.clone().multiply(distance));
                candidate.setX(Math.floor(candidate.getX()) + 0.5);
                candidate.setY(Math.floor(candidate.getY()));
                candidate.setZ(Math.floor(candidate.getZ()) + 0.5);
                candidates.add(candidate);
            }
            tryDashCandidate(player, candidates, 0, start, isAdmin);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.THUNDER_STAFF_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "thunder_staff", 100)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "thunder_staff"));
                return;
            }
            RayTraceResult ray = player.rayTraceBlocks(50);
            Location target = ray != null && ray.getHitBlock() != null
                    ? ray.getHitBlock().getLocation().add(0.5, 1.0, 0.5)
                    : player.getLocation();
            org.bukkit.World targetWorld = target.getWorld();
            if (targetWorld != null) {
                plugin.getServer().getRegionScheduler().run(plugin, target, task -> {
                    targetWorld.strikeLightning(target);
                    targetWorld.playSound(target, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.0f);
                    targetWorld.spawnParticle(Particle.ELECTRIC_SPARK, target, 30,
                            0.5, 1.0, 0.5, 0.1);
                    targetWorld.spawnParticle(Particle.CLOUD, target, 15,
                            0.5, 0.5, 0.5, 0.1);
                });
            }
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.SHADOW_WEB_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "shadow_web", 200)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "shadow_web"));
                return;
            }
            Location center = player.getLocation();
            UUID playerId = player.getUniqueId();
            FoliaEntityTasks.forNearbyEntities(plugin, player.getWorld(), center, 5, 5, 5,
                    entity -> {
                if (entity instanceof LivingEntity living && !entity.getUniqueId().equals(playerId)) {
                    living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 3));
                    living.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                }
            });
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_SPIDER_AMBIENT, 1.0f, 0.5f);
            for (int i = 0; i < 30; i++) {
                player.getWorld().spawnParticle(Particle.SMOKE, player.getLocation().add(Math.random() * 6 - 3, Math.random() * 3, Math.random() * 6 - 3), 1, 0, 0, 0, 0);
                player.getWorld().spawnParticle(Particle.WITCH, player.getLocation().add(Math.random() * 6 - 3, Math.random() * 3, Math.random() * 6 - 3), 1, 0, 0, 0, 0);
            }
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.TIDE_STAFF_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "tide_staff", 160)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "tide_staff"));
                return;
            }
            Location center = player.getLocation();
            UUID playerId = player.getUniqueId();
            FoliaEntityTasks.forNearbyEntities(plugin, player.getWorld(), center, 5, 5, 5,
                    entity -> {
                if (entity instanceof LivingEntity living && !entity.getUniqueId().equals(playerId)) {
                    Vector away = living.getLocation().toVector()
                            .subtract(center.toVector()).normalize().multiply(1.5).setY(0.5);
                    living.setVelocity(away);
                    living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
                }
            });
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_BUCKET_EMPTY, 1.0f, 0.5f);
            for (int i = 0; i < 40; i++) {
                double angle = Math.random() * Math.PI * 2;
                double radius = Math.random() * 4;
                player.getWorld().spawnParticle(Particle.SPLASH, player.getLocation().add(Math.cos(angle) * radius, 0.5, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
                player.getWorld().spawnParticle(Particle.BUBBLE, player.getLocation().add(Math.cos(angle) * radius, 0.5, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
            }
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.VORTEX_SCROLL_KEY, PersistentDataType.BYTE)) {
            useVortexScroll(event, player, item, isOffHand, isAdmin);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.DARK_ORB_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "dark_orb", 600)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "dark_orb"));
                return;
            }
            Location center = player.getLocation();
            worldEffects.removeLightSources(center);
            player.getWorld().playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.5f);
            player.getWorld().spawnParticle(Particle.SMOKE, center, 50, 5, 5, 5, 0.1);
            return;
        }

        if (meta.getPersistentDataContainer().has(AdminMenu.LIFE_SEED_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "life_seed", 100)) {
                player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "life_seed"));
                return;
            }
            Location center = player.getLocation();
            World world = player.getWorld();
            int minChunkX = (center.getBlockX() - 8) >> 4;
            int maxChunkX = (center.getBlockX() + 8) >> 4;
            int minChunkZ = (center.getBlockZ() - 8) >> 4;
            int maxChunkZ = (center.getBlockZ() + 8) >> 4;
            AtomicInteger grown = new AtomicInteger();
            AtomicInteger pending = new AtomicInteger(
                    (maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1));
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                    int currentChunkX = chunkX;
                    int currentChunkZ = chunkZ;
                    Location chunkLocation = new Location(world, chunkX * 16 + 8,
                            center.getBlockY(), chunkZ * 16 + 8);
                    plugin.getServer().getRegionScheduler().run(plugin, chunkLocation, task -> {
                        if (world.isChunkLoaded(currentChunkX, currentChunkZ)) {
                            int startX = Math.max(center.getBlockX() - 8, currentChunkX * 16);
                            int endX = Math.min(center.getBlockX() + 8, currentChunkX * 16 + 15);
                            int startZ = Math.max(center.getBlockZ() - 8, currentChunkZ * 16);
                            int endZ = Math.min(center.getBlockZ() + 8, currentChunkZ * 16 + 15);
                            int startY = Math.max(world.getMinHeight(), center.getBlockY() - 3);
                            int endY = Math.min(world.getMaxHeight() - 1, center.getBlockY() + 3);
                            for (int x = startX; x <= endX; x++) {
                                for (int y = startY; y <= endY; y++) {
                                    for (int z = startZ; z <= endZ; z++) {
                                        Block block = world.getBlockAt(x, y, z);
                                        if (!(block.getBlockData() instanceof Ageable ageable)
                                                || ageable.getAge() >= ageable.getMaximumAge()) continue;
                                        ageable.setAge(ageable.getMaximumAge());
                                        block.setBlockData(ageable);
                                        grown.incrementAndGet();
                                        Location particleLocation = block.getLocation()
                                                .add(0.5, 0.5, 0.5);
                                        world.spawnParticle(Particle.HAPPY_VILLAGER,
                                                particleLocation, 3, 0.1, 0.1, 0.1, 0.01);
                                        world.spawnParticle(Particle.COMPOSTER,
                                                particleLocation, 2, 0.1, 0.1, 0.1, 0.01);
                                    }
                                }
                            }
                        }
                        finishSeed(player, item, isOffHand, grown, pending);
                    });
                }
            }
            player.getWorld().playSound(center, Sound.BLOCK_GRASS_BREAK, 1.0f, 1.0f);
        }
    }

    private void applySingularity(Location center, UUID casterId) {
        World world = center.getWorld();
        if (world == null) return;
        FoliaEntityTasks.forNearbyEntities(plugin, world, center, 7, 7, 7, entity -> {
            if (entity instanceof LivingEntity target && !entity.getUniqueId().equals(casterId)
                    && target.getLocation().distanceSquared(center) <= 49) {
                Vector pull = center.toVector().subtract(target.getLocation().toVector());
                if (pull.lengthSquared() > 0) {
                    target.setVelocity(pull.normalize().multiply(1.5).setY(0.45));
                }
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
            }
        });
        plugin.getServer().getRegionScheduler().run(plugin, center, task -> {
            world.playSound(center, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 1.0f, 0.7f);
            world.spawnParticle(Particle.PORTAL, center, 60, 1.5, 1.5, 1.5, 0.2);
            world.spawnParticle(Particle.REVERSE_PORTAL, center, 30, 1, 1, 1, 0.1);
        });
    }

    private void finishSeed(Player player, ItemStack item, boolean isOffHand,
                            AtomicInteger grown, AtomicInteger pending) {
        if (pending.decrementAndGet() != 0) return;
        int grownCount = grown.get();
        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) return;
            player.sendMessage("§aВыращено культур: " + grownCount);
            LocationSafety.consumeItem(player, item, isOffHand);
        }, () -> {});
    }

    private void useVortexScroll(PlayerInteractEvent event, Player player, ItemStack item, boolean isOffHand, boolean isAdmin) {
        event.setCancelled(true);
        if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "vortex_scroll", 200)) {
            player.sendMessage("§cКД: " + plugin.getCooldownManager().formatRemaining(player, "vortex_scroll"));
            return;
        }
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();
        List<Location> candidates = new ArrayList<>();
        for (double distance = 0.5; distance <= 10.0; distance += 0.15) {
            Location point = eye.clone().add(direction.clone().multiply(distance));
            Location feet = point.clone();
            feet.setY(Math.floor(point.getY() - player.getEyeHeight()));
            feet.setX(Math.floor(feet.getX()) + 0.5);
            feet.setZ(Math.floor(feet.getZ()) + 0.5);
            candidates.add(feet);
        }
        tryVortexCandidate(player, candidates, 0, item.clone(), isOffHand);
    }

    private void tryVortexCandidate(Player player, List<Location> candidates, int index,
                                    ItemStack itemSnapshot, boolean isOffHand) {
        if (index >= candidates.size()) {
            player.getScheduler().run(plugin, task ->
                    player.sendMessage("§cНет подходящего места для телепорта в радиусе 10 блоков."),
                    () -> {});
            return;
        }
        Location destination = candidates.get(index);
        LocationSafety.isSafeStanding(plugin, destination, safe -> {
            if (!safe) {
                tryVortexCandidate(player, candidates, index + 1, itemSnapshot, isOffHand);
                return;
            }
            player.teleportAsync(destination, PlayerTeleportEvent.TeleportCause.PLUGIN)
                    .thenAccept(success -> player.getScheduler().run(plugin, task -> {
                        if (!player.isOnline()) return;
                        if (!success) {
                            player.sendMessage("§cТелепорт отменён.");
                            return;
                        }
                        ItemStack current = isOffHand
                                ? player.getInventory().getItemInOffHand()
                                : player.getInventory().getItemInMainHand();
                        if (current == null || !current.isSimilar(itemSnapshot)) {
                            player.sendMessage("§cПредмет пропал из руки, телепорт бесплатный.");
                            return;
                        }
                        player.getWorld().playSound(destination,
                                Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
                        player.getWorld().spawnParticle(Particle.PORTAL, destination,
                                30, 0.5, 0.5, 0.5, 0.1);
                        player.getWorld().spawnParticle(Particle.CLOUD, destination,
                                15, 0.3, 0.3, 0.3, 0.05);
                        if (current.getAmount() > 1) current.setAmount(current.getAmount() - 1);
                        else if (isOffHand) {
                            player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
                        } else {
                            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
                        }
                    }, null));
        });
    }

    private void tryDashCandidate(Player player, List<Location> candidates, int index,
                                  Location start, boolean isAdmin) {
        if (index >= candidates.size()) {
            player.getScheduler().run(plugin, task ->
                    player.sendMessage("§cВпереди нет безопасного места для рывка."),
                    () -> {});
            return;
        }
        Location destination = candidates.get(index);
        LocationSafety.isSafeStanding(plugin, destination, safe -> {
            if (!safe) {
                tryDashCandidate(player, candidates, index + 1, start, isAdmin);
                return;
            }
            player.getScheduler().run(plugin, playerTask -> {
                if (!player.isOnline()) return;
                if (!isAdmin && !plugin.getCooldownManager().tryUse(player, "star_dash", 600)) return;
                player.teleportAsync(destination, PlayerTeleportEvent.TeleportCause.PLUGIN)
                        .thenAccept(success -> player.getScheduler().run(plugin, task -> {
                            if (!player.isOnline()) return;
                            if (!success) {
                                player.sendMessage("§cРывок отменён.");
                                plugin.getCooldownManager().clear(player, "star_dash");
                                return;
                            }
                            player.getWorld().spawnParticle(Particle.PORTAL, start,
                                    24, 0.4, 0.7, 0.4, 0.08);
                            player.getWorld().spawnParticle(Particle.END_ROD, destination,
                                    18, 0.4, 0.7, 0.4, 0.06);
                            player.getWorld().playSound(destination,
                                    Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.5f);
                        }, null));
            }, null);
        });
    }
}
