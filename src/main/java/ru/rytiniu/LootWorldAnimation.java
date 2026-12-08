package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

public final class LootWorldAnimation implements Listener {
    public enum Style { ORBIT, SPIRAL, VORTEX, PULSE, RISE, CONSTELLATION, CARDS, CINEMATIC }

    private final RytiniuPlugin plugin;
    private final Map<UUID, Scene> scenes = new ConcurrentHashMap<>();
    private final Map<UUID, CardsScene> cardsScenes = new ConcurrentHashMap<>();

    public LootWorldAnimation(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isPlaying(UUID playerId) {
        return scenes.containsKey(playerId) || cardsScenes.containsKey(playerId);
    }

    /**
     * Стандартный вход для не-CARDS стилей (reward выдаётся целиком).
     */
    public boolean start(Player player, String boxId, ItemStack boxSnapshot,
                         ItemStack reward, List<ItemStack> candidates,
                         boolean isOffHand, Style style,
                         Runnable onFinish, Runnable onAbort) {
        if (style == Style.CARDS) {
            return startCards(player, boxSnapshot, reward, candidates,
                    chosen -> onFinish.run(), onAbort);
        }
        if (style == Style.CINEMATIC) {
            return startCinematic(player, boxSnapshot, reward, onFinish, onAbort);
        }
        return startStandard(player, boxId, boxSnapshot, reward, candidates, isOffHand, style, onFinish, onAbort);
    }

    /**
     * CARDS: за каждым блоком — своя награда. onFinishReward получает выбранную награду.
     */
    public boolean startCards(Player player, ItemStack boxSnapshot, ItemStack fallbackReward,
                              List<ItemStack> candidates, Consumer<ItemStack> onFinishReward,
                              Runnable onAbort) {
        UUID id = player.getUniqueId();
        if (cardsScenes.containsKey(id) || scenes.containsKey(id)) return false;

        Location base = computeCenter(player);
        if (base == null) return false;

        CardsScene scene = new CardsScene(id, player, boxSnapshot, fallbackReward, candidates,
                onFinishReward, onAbort, base);
        cardsScenes.put(id, scene);

        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) { abortCards(scene, "Игрок вышел."); return; }
            scene.spawnBlocks();
        }, () -> abortCards(scene, "Ошибка региона."));

        return true;
    }

    private boolean startStandard(Player player, String boxId, ItemStack boxSnapshot,
                                  ItemStack reward, List<ItemStack> candidates,
                                  boolean isOffHand, Style style,
                                  Runnable onFinish, Runnable onAbort) {
        UUID id = player.getUniqueId();
        if (scenes.containsKey(id)) return false;
        int max = plugin.getConfig().getInt("loot.world-animation.max-concurrent", 20);
        if (scenes.size() >= max) return false;

        int duration = plugin.getConfig().getInt("loot.world-animation.duration-ticks", 200);
        int orbitCount = Math.max(2, plugin.getConfig().getInt("loot.world-animation.orbit-count", 8));
        double radius = plugin.getConfig().getDouble("loot.world-animation.radius", 3.0);
        double maxDistance = plugin.getConfig().getDouble("loot.world-animation.max-distance", 14.0);
        float itemScale = (float) plugin.getConfig().getDouble("loot.world-animation.item-scale", 1.8);
        int interpolation = Math.max(2, plugin.getConfig().getInt("loot.world-animation.interpolation-ticks", 4));
        boolean perTickStyle = (style == Style.PULSE || style == Style.RISE);
        int period = perTickStyle ? 1 : interpolation;

        Scene scene = new Scene(id, player, boxSnapshot, reward, isOffHand, style,
                onFinish, onAbort, itemScale, interpolation, perTickStyle);
        scenes.put(id, scene);

        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) { abort(scene, "Игрок вышел."); return; }
            Location center = computeCenter(player);
            if (center == null) { abort(scene, "Не удалось вычислить центр."); return; }
            scene.center = center;
            scene.world = center.getWorld();

            scene.spawnOrbit(candidates, orbitCount);
            scene.spawnBoxDisplay();
            scene.playStartSound();

            scene.task = plugin.getServer().getRegionScheduler().runAtFixedRate(
                    plugin, center, tickTask -> {
                        if (!player.isOnline()) {
                            abort(scene, "Игрок вышел.");
                            tickTask.cancel();
                            return;
                        }
                        if (player.getLocation().distanceSquared(center) > maxDistance * maxDistance) {
                            abort(scene, "Слишком далеко от сцены.");
                            tickTask.cancel();
                            return;
                        }
                        scene.tick(duration, radius, period);
                        if (scene.finished) tickTask.cancel();
                    }, 1L, period);
        }, () -> abort(scene, "Регион недоступен."));

        return true;
    }

    private boolean startCinematic(Player player, ItemStack boxSnapshot, ItemStack reward,
                                   Runnable onFinish, Runnable onAbort) {
        UUID id = player.getUniqueId();
        if (scenes.containsKey(id) || cardsScenes.containsKey(id)) return false;

        Location center = computeCenter(player);
        if (center == null) return false;

        Scene scene = new Scene(id, player, boxSnapshot, reward, false, Style.CINEMATIC,
                onFinish, onAbort, 2.0f, 4, true);
        scenes.put(id, scene);

        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) { abort(scene, "Игрок вышел."); return; }
            scene.center = center;
            scene.world = center.getWorld();
            scene.spawnCinematic();
            scene.playStartSound();
            player.getScheduler().runDelayed(plugin, t -> {
                if (scene.finished) return;
                scene.finished = true;
                scene.cleanupEntities();
                scenes.remove(id, scene);
                player.getWorld().playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                if (onFinish != null) onFinish.run();
            }, null, 120L);
        }, () -> abort(scene, "Ошибка региона."));

        return true;
    }

    public void abortAll(Player player) {
        Scene scene = scenes.get(player.getUniqueId());
        if (scene != null) abort(scene, "Анимация отменена.");
        CardsScene cards = cardsScenes.get(player.getUniqueId());
        if (cards != null) abortCards(cards, "Анимация отменена.");
    }

    public void abortAll() {
        for (Scene scene : new ArrayList<>(scenes.values())) abort(scene, "Плагин выключается.");
        for (CardsScene cards : new ArrayList<>(cardsScenes.values())) abortCards(cards, "Плагин выключается.");
    }

    private void abort(Scene scene, String reason) {
        if (!scenes.remove(scene.playerId, scene)) return;
        scene.cancelTask();
        if (scene.player.isOnline()) {
            scene.player.getScheduler().run(plugin, task -> {
                scene.cleanupEntities();
                if (scene.onAbort != null) scene.onAbort.run();
                scene.player.sendMessage(Component.text(reason, NamedTextColor.GRAY));
            }, () -> {
                scene.cleanupEntities();
                if (scene.onAbort != null) scene.onAbort.run();
            });
        } else {
            scene.cleanupEntities();
            if (scene.onAbort != null) scene.onAbort.run();
        }
    }

    private void abortCards(CardsScene scene, String reason) {
        if (!cardsScenes.remove(scene.playerId, scene)) return;
        if (scene.player.isOnline()) {
            scene.player.getScheduler().run(plugin, task -> {
                scene.cleanup();
                if (scene.onAbort != null) scene.onAbort.run();
                scene.player.sendMessage(Component.text(reason, NamedTextColor.GRAY));
            }, () -> {
                scene.cleanup();
                if (scene.onAbort != null) scene.onAbort.run();
            });
        } else {
            scene.cleanup();
            if (scene.onAbort != null) scene.onAbort.run();
        }
    }

    private Location computeCenter(Player player) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().setY(0);
        if (dir.lengthSquared() < 1.0E-6) dir = new Vector(0, 0, 1);
        else dir.normalize();
        double distance = plugin.getConfig().getDouble("loot.world-animation.distance", 4.5);
        double height = plugin.getConfig().getDouble("loot.world-animation.height-offset", 1.2);
        Location center = eye.clone().add(dir.multiply(distance))
                .add(0, height - eye.getY() + player.getLocation().getY(), 0);
        World world = center.getWorld();
        if (world == null) return null;
        if (!world.isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)) {
            world.getChunkAt(center).load();
        }
        return center;
    }

    @EventHandler
    public void onCardClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        Player player = event.getPlayer();
        CardsScene scene = cardsScenes.get(player.getUniqueId());
        if (scene == null) return;

        Location clickedLoc = clicked.getLocation();
        Integer index = scene.indexOfBlock(clickedLoc);
        if (index == null) return;

        event.setCancelled(true);
        cardsScenes.remove(player.getUniqueId());
        ItemStack chosen = scene.rewardAt(index);
        scene.cleanup();
        player.getWorld().playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,
                clickedLoc.clone().add(0.5, 1.0, 0.5), 50, 0.5, 0.5, 0.5, 0.1);
        if (scene.onFinishReward != null && chosen != null) scene.onFinishReward.accept(chosen);
    }

    private final class Scene {
        private final UUID playerId;
        private final Player player;
        private final ItemStack boxSnapshot;
        private final ItemStack reward;
        private final boolean isOffHand;
        private final Style style;
        private final Runnable onFinish;
        private final Runnable onAbort;
        private final float itemScale;
        private final int interpolation;
        private final boolean perTickStyle;
        private final List<ItemDisplay> orbit = new ArrayList<>();
        private Location center;
        private World world;
        private ItemDisplay boxDisplay;
        private TextDisplay titleDisplay;
        private TextDisplay subtitleDisplay;
        private ScheduledTask task;
        private int tick;
        private boolean finished;
        private double orbitAngle;
        private double spiralAngle;
        private double vortexAngle;

        private Scene(UUID playerId, Player player, ItemStack boxSnapshot, ItemStack reward,
                      boolean isOffHand, Style style, Runnable onFinish, Runnable onAbort,
                      float itemScale, int interpolation, boolean perTickStyle) {
            this.playerId = playerId;
            this.player = player;
            this.boxSnapshot = boxSnapshot;
            this.reward = reward;
            this.isOffHand = isOffHand;
            this.style = style;
            this.onFinish = onFinish;
            this.onAbort = onAbort;
            this.itemScale = itemScale;
            this.interpolation = interpolation;
            this.perTickStyle = perTickStyle;
        }

        // --- Кино-камера: титры, зум, спираль частиц ---
        private void spawnCinematic() {
            ItemStack rewardCopy = reward.clone();
            rewardCopy.setAmount(1);
            ItemDisplay display = world.spawn(center, ItemDisplay.class, entity -> {
                entity.setItemStack(rewardCopy);
                entity.setBillboard(Display.Billboard.FIXED);
                entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                entity.setViewRange(64f);
                entity.setDisplayWidth(3.0f);
                entity.setDisplayHeight(3.0f);
                entity.setInterpolationDuration(10);
                entity.setInterpolationDelay(0);
                entity.setTeleportDuration(10);
                entity.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0), new Quaternionf(),
                        new Vector3f(0.3f, 0.3f, 0.3f), new Quaternionf()));
            });
            orbit.add(display);

            titleDisplay = world.spawn(center.clone().add(0, 2.8, 0), TextDisplay.class, entity -> {
                entity.text(Component.text("✦ ЛЕГЕНДА ✦", NamedTextColor.GOLD));
                entity.setBillboard(Display.Billboard.CENTER);
                entity.setViewRange(48f);
                entity.setSeeThrough(true);
                entity.setShadowed(true);
            });
            subtitleDisplay = world.spawn(center.clone().add(0, 2.2, 0), TextDisplay.class, entity -> {
                entity.text(Component.text("Лутбокс открыт...", NamedTextColor.GRAY));
                entity.setBillboard(Display.Billboard.CENTER);
                entity.setViewRange(48f);
                entity.setSeeThrough(true);
                entity.setShadowed(true);
            });

            world.playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 0.8f);
            world.playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.4f);

            task = plugin.getServer().getRegionScheduler().runAtFixedRate(plugin, center, tickTask -> {
                if (!player.isOnline()) { tickTask.cancel(); return; }
                tick++;
                double angle = tick * 0.12;
                double scale = 0.3 + Math.min(1.7, tick * 0.03); // 0.3 → 2.0
                float y = (float) (Math.sin(tick * 0.08) * 0.4);
                float fScale = (float) scale;
                Quaternionf rot = new Quaternionf().rotateY((float) angle);
                display.setTransformation(new Transformation(
                        new Vector3f(0, y, 0), rot,
                        new Vector3f(fScale, fScale, fScale), new Quaternionf()));

                if (tick % 3 == 0) {
                    double a = tick * 0.5;
                    double r = 1.5 + Math.sin(tick * 0.1) * 0.5;
                    world.spawnParticle(Particle.END_ROD,
                            center.clone().add(Math.cos(a) * r, 1.0 + Math.sin(a) * 0.5, Math.sin(a) * r),
                            2, 0.05, 0.05, 0.05, 0.01);
                    world.spawnParticle(Particle.SOUL_FIRE_FLAME,
                            center.clone().add(Math.cos(-a) * r, 1.0 + Math.cos(a) * 0.5, Math.sin(-a) * r),
                            2, 0.05, 0.05, 0.05, 0.01);
                }
                if (tick == 60 && titleDisplay != null && titleDisplay.isValid()) {
                    titleDisplay.text(Component.text("✦ " + rewardName() + " ✦", NamedTextColor.GOLD));
                }
                if (tick == 80 && subtitleDisplay != null && subtitleDisplay.isValid()) {
                    subtitleDisplay.text(Component.text("Поздравляем!", NamedTextColor.GREEN));
                }
                if (tick % 20 == 0) {
                    world.playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, 1.0f + tick * 0.01f);
                }
                if (tick >= 120) tickTask.cancel();
            }, 1L, 1L);
        }

        private String rewardName() {
            var meta = reward.getItemMeta();
            if (meta != null && meta.hasItemName()) {
                return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                        .plainText().serialize(meta.itemName());
            }
            return reward.getType().name();
        }

        private void spawnOrbit(List<ItemStack> candidates, int count) {
            if (candidates.isEmpty()) return;
            for (int i = 0; i < count; i++) {
                ItemStack stack = candidates.get(i % candidates.size()).clone();
                stack.setAmount(1);
                ItemDisplay display = world.spawn(center, ItemDisplay.class, entity -> {
                    entity.setItemStack(stack);
                    entity.setBillboard(Display.Billboard.FIXED);
                    entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                    entity.setViewRange(24f);
                    entity.setDisplayWidth(1.6f);
                    entity.setDisplayHeight(1.6f);
                    entity.setInterpolationDuration(perTickStyle ? 0 : interpolation);
                    entity.setInterpolationDelay(0);
                    entity.setTeleportDuration(perTickStyle ? 0 : interpolation);
                    entity.setTransformation(new Transformation(
                            new Vector3f(0, 0, 0),
                            new Quaternionf(),
                            new Vector3f(itemScale, itemScale, itemScale),
                            new Quaternionf()));
                });
                orbit.add(display);
            }
        }

        private void spawnBoxDisplay() {
            ItemStack box = boxSnapshot.clone();
            box.setAmount(1);
            boxDisplay = world.spawn(center, ItemDisplay.class, entity -> {
                entity.setItemStack(box);
                entity.setBillboard(Display.Billboard.FIXED);
                entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                entity.setViewRange(24f);
                entity.setDisplayWidth(2.0f);
                entity.setDisplayHeight(2.0f);
                entity.setInterpolationDuration(perTickStyle ? 0 : interpolation);
                entity.setInterpolationDelay(0);
                entity.setTeleportDuration(perTickStyle ? 0 : interpolation);
                entity.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0),
                        new Quaternionf(),
                        new Vector3f(itemScale * 1.4f, itemScale * 1.4f, itemScale * 1.4f),
                        new Quaternionf()));
            });
            titleDisplay = world.spawn(center.clone().add(0, 2.4, 0), TextDisplay.class, entity -> {
                entity.text(Component.text("✦", NamedTextColor.GOLD));
                entity.setBillboard(Display.Billboard.CENTER);
                entity.setViewRange(24f);
                entity.setSeeThrough(true);
                entity.setShadowed(true);
            });
        }

        private void playStartSound() {
            world.playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.4f);
        }

        private void tick(int duration, double radius, int period) {
            if (finished) return;
            tick++;
            double progress = Math.min(1.0, tick / (double) duration);
            double eased = easeInOutCubic(progress);

            double step = perTickStyle ? 1.0 : period;
            double orbitSpeed = 0.10 + 0.05 * Math.sin(progress * Math.PI);
            orbitAngle += orbitSpeed * step;
            spiralAngle += 0.12 * step;
            vortexAngle += 0.18 * step;

            switch (style) {
                case ORBIT -> tickOrbit(radius, eased);
                case SPIRAL -> tickSpiral(radius, eased);
                case VORTEX -> tickVortex(radius, eased);
                case PULSE -> tickPulse(radius, eased);
                case RISE -> tickRise(radius, eased);
                case CONSTELLATION -> tickConstellation(radius, eased);
                default -> {}
            }

            if (boxDisplay != null && boxDisplay.isValid()) {
                float scale = itemScale * 1.4f;
                Quaternionf rot = new Quaternionf().rotateY((float) Math.toRadians(tick * 2.0 * step));
                boxDisplay.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }

            if (tick % 5 == 0) emitParticles(eased);
            if (tick % 12 == 0) {
                world.playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME,
                        0.25f, (float) (0.8f + eased * 1.2f));
            }

            if (tick >= duration && !finished) {
                finished = true;
                finish();
            }
        }

        private void tickOrbit(double radius, double eased) {
            int count = orbit.size();
            double r = radius * (1.0 - eased * 0.35);
            for (int i = 0; i < count; i++) {
                ItemDisplay d = orbit.get(i);
                if (d == null || !d.isValid()) continue;
                double angle = orbitAngle + i * (Math.PI * 2 / count);
                float x = (float) (Math.cos(angle) * r);
                float z = (float) (Math.sin(angle) * r);
                float y = (float) (Math.sin(angle * 2) * 0.35);
                Quaternionf rot = new Quaternionf().rotateY((float) angle);
                float scale = itemScale * (0.9f + (float) (0.15 * Math.sin(angle * 2)));
                d.setTransformation(new Transformation(
                        new Vector3f(x, y, z),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }
        }

        private void tickSpiral(double radius, double eased) {
            int count = orbit.size();
            for (int i = 0; i < count; i++) {
                ItemDisplay d = orbit.get(i);
                if (d == null || !d.isValid()) continue;
                double t = (i / (double) Math.max(1, count)) + eased * 0.5;
                double angle = spiralAngle + t * Math.PI * 4;
                double r = radius * (1.0 - t * 0.6);
                double y = Math.sin(t * Math.PI * 2) * 1.8 - t * 2.2;
                float x = (float) (Math.cos(angle) * r);
                float z = (float) (Math.sin(angle) * r);
                Quaternionf rot = new Quaternionf().rotateY((float) angle);
                float scale = itemScale * (0.8f + (float) (0.25 * Math.sin(t * Math.PI)));
                d.setTransformation(new Transformation(
                        new Vector3f(x, (float) y, z),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }
        }

        private void tickVortex(double radius, double eased) {
            int count = orbit.size();
            for (int i = 0; i < count; i++) {
                ItemDisplay d = orbit.get(i);
                if (d == null || !d.isValid()) continue;
                int layer = i % 3 - 1;
                double layerY = layer * 1.4;
                double angle = vortexAngle + i * (Math.PI * 2 / count) * (1.0 + layer * 0.1);
                double r = radius * (1.0 - eased * 0.5) * (1.0 + layer * 0.15);
                float x = (float) (Math.cos(angle) * r);
                float z = (float) (Math.sin(angle) * r);
                Quaternionf rot = new Quaternionf().rotateY((float) angle * 2f);
                float scale = itemScale * (0.9f + (float) (0.1 * layer));
                d.setTransformation(new Transformation(
                        new Vector3f(x, (float) layerY, z),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }
        }

        private void tickPulse(double radius, double eased) {
            int count = orbit.size();
            double pulse = Math.sin(tick * 0.08) * 0.3 + 0.7;
            double r = radius * pulse * (1.0 - eased * 0.3);
            for (int i = 0; i < count; i++) {
                ItemDisplay d = orbit.get(i);
                if (d == null || !d.isValid()) continue;
                double angle = orbitAngle + i * (Math.PI * 2 / count);
                float x = (float) (Math.cos(angle) * r);
                float z = (float) (Math.sin(angle) * r);
                Quaternionf rot = new Quaternionf().rotateY((float) angle);
                float scale = itemScale * (0.8f + (float) (0.3 * pulse));
                d.setTransformation(new Transformation(
                        new Vector3f(x, 0f, z),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }
        }

        private void tickRise(double radius, double eased) {
            int count = orbit.size();
            for (int i = 0; i < count; i++) {
                ItemDisplay d = orbit.get(i);
                if (d == null || !d.isValid()) continue;
                double offset = i / (double) Math.max(1, count);
                double phase = (tick * 0.004 + offset) % 1.0;
                double y = -2.2 + phase * 4.4;
                double angle = spiralAngle + offset * Math.PI * 2;
                double r = radius * (1.0 - phase * 0.5) * (1.0 - eased * 0.2);
                float x = (float) (Math.cos(angle) * r);
                float z = (float) (Math.sin(angle) * r);
                Quaternionf rot = new Quaternionf().rotateY((float) angle);
                float scale = itemScale * (0.6f + (float) (phase * 0.5));
                d.setTransformation(new Transformation(
                        new Vector3f(x, (float) y, z),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }
        }

        private void tickConstellation(double radius, double eased) {
            int count = orbit.size();
            for (int i = 0; i < count; i++) {
                ItemDisplay d = orbit.get(i);
                if (d == null || !d.isValid()) continue;
                double phi = Math.acos(1 - 2 * (i + 0.5) / count);
                double theta = Math.PI * (1 + Math.sqrt(5)) * i + orbitAngle;
                double r = radius * (1.0 - eased * 0.2);
                float x = (float) (r * Math.sin(phi) * Math.cos(theta));
                float y = (float) (r * Math.cos(phi));
                float z = (float) (r * Math.sin(phi) * Math.sin(theta));
                Quaternionf rot = new Quaternionf().rotateY((float) theta);
                float scale = itemScale * (0.8f + (float) (0.2 * Math.sin(theta * 2)));
                d.setTransformation(new Transformation(
                        new Vector3f(x, y, z),
                        rot,
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()));
            }
        }

        private void emitParticles(double eased) {
            int count = switch (style) {
                case ORBIT -> 5; case SPIRAL -> 7; case VORTEX -> 6;
                case PULSE -> 5; case RISE -> 4; case CONSTELLATION -> 7;
                default -> 5;
            };
            Particle particle = switch (style) {
                case ORBIT -> Particle.END_ROD; case SPIRAL -> Particle.SOUL_FIRE_FLAME;
                case VORTEX -> Particle.ELECTRIC_SPARK; case PULSE -> Particle.HEART;
                case RISE -> Particle.CLOUD; case CONSTELLATION -> Particle.END_ROD;
                default -> Particle.END_ROD;
            };
            for (int i = 0; i < count; i++) {
                double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
                double r = 1.0 + ThreadLocalRandom.current().nextDouble(2.5);
                double y = ThreadLocalRandom.current().nextDouble(-0.5, 2.0);
                world.spawnParticle(particle,
                        center.clone().add(Math.cos(a) * r, y, Math.sin(a) * r),
                        1, 0.02, 0.02, 0.02, 0.01);
            }
        }

        private void finish() {
            for (ItemDisplay d : orbit) {
                if (d != null && d.isValid()) {
                    d.setInterpolationDuration(8);
                    d.setTransformation(new Transformation(
                            new Vector3f(0, 0, 0),
                            new Quaternionf(),
                            new Vector3f(0.01f, 0.01f, 0.01f),
                            new Quaternionf()));
                }
            }
            world.spawnParticle(Particle.TOTEM_OF_UNDYING, center, 150, 1.4, 1.4, 1.4, 0.2);
            world.spawnParticle(Particle.ENCHANT, center, 120, 1.6, 1.6, 1.6, 0.3);
            world.playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);

            ItemStack rewardCopy = reward.clone();
            rewardCopy.setAmount(1);
            ItemDisplay rewardDisplay = world.spawn(center, ItemDisplay.class, entity -> {
                entity.setItemStack(rewardCopy);
                entity.setBillboard(Display.Billboard.FIXED);
                entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                entity.setViewRange(24f);
                entity.setDisplayWidth(2.0f);
                entity.setDisplayHeight(2.0f);
                entity.setInterpolationDuration(8);
                entity.setInterpolationDelay(6);
                entity.setTeleportDuration(8);
                entity.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0),
                        new Quaternionf(),
                        new Vector3f(0.01f, 0.01f, 0.01f),
                        new Quaternionf()));
            });
            plugin.getServer().getRegionScheduler().runDelayed(plugin, center, task -> {
                if (rewardDisplay.isValid()) {
                    rewardDisplay.setTransformation(new Transformation(
                            new Vector3f(0, 0, 0),
                            new Quaternionf(),
                            new Vector3f(itemScale * 2.0f, itemScale * 2.0f, itemScale * 2.0f),
                            new Quaternionf()));
                }
            }, 6L);

            player.getScheduler().run(plugin, task -> {
                if (player.isOnline()) {
                    scenes.remove(playerId, this);
                    cleanupEntities();
                    if (onFinish != null) onFinish.run();
                    plugin.getServer().getRegionScheduler().runDelayed(plugin, center, delayed -> {
                        if (rewardDisplay.isValid()) rewardDisplay.remove();
                    }, 120L);
                } else {
                    scenes.remove(playerId, this);
                    cleanupEntities();
                    if (rewardDisplay.isValid()) rewardDisplay.remove();
                }
            }, () -> {
                scenes.remove(playerId, this);
                cleanupEntities();
                if (rewardDisplay.isValid()) rewardDisplay.remove();
            });
        }

        private void cancelTask() {
            if (task != null) { try { task.cancel(); } catch (Throwable ignored) {} task = null; }
        }

        private void cleanupEntities() {
            for (ItemDisplay d : orbit) { if (d != null && d.isValid()) d.remove(); }
            orbit.clear();
            if (boxDisplay != null && boxDisplay.isValid()) boxDisplay.remove();
            boxDisplay = null;
            if (titleDisplay != null && titleDisplay.isValid()) titleDisplay.remove();
            titleDisplay = null;
            if (subtitleDisplay != null && subtitleDisplay.isValid()) subtitleDisplay.remove();
            subtitleDisplay = null;
        }
    }

    private final class CardsScene {
        private final UUID playerId;
        private final Player player;
        private final ItemStack boxSnapshot;
        private final ItemStack fallbackReward;
        private final List<ItemStack> candidates;
        private final Consumer<ItemStack> onFinishReward;
        private final Runnable onAbort;
        private final Location base;
        private final List<Location> blockLocations = new ArrayList<>();
        private final List<Material> originalBlocks = new ArrayList<>();
        private final List<ItemStack> rewards = new ArrayList<>();
        private final List<ItemDisplay> displays = new ArrayList<>();
        private final List<ScheduledTask> tasks = new ArrayList<>();

        private CardsScene(UUID playerId, Player player, ItemStack boxSnapshot, ItemStack fallbackReward,
                           List<ItemStack> candidates, Consumer<ItemStack> onFinishReward,
                           Runnable onAbort, Location base) {
            this.playerId = playerId;
            this.player = player;
            this.boxSnapshot = boxSnapshot;
            this.fallbackReward = fallbackReward;
            this.candidates = candidates;
            this.onFinishReward = onFinishReward;
            this.onAbort = onAbort;
            this.base = base;
        }

        private void spawnBlocks() {
            World world = base.getWorld();
            if (world == null) return;
            double[] offsets = {-1.5, 0, 1.5};
            Material[] blockTypes = {Material.AMETHYST_BLOCK, Material.DIAMOND_BLOCK, Material.EMERALD_BLOCK};

            List<ItemStack> chosen = new ArrayList<>();
            if (candidates != null && !candidates.isEmpty()) {
                for (int i = 0; i < 3; i++) {
                    ItemStack pick = candidates.get(i % candidates.size()).clone();
                    pick.setAmount(1);
                    chosen.add(pick);
                }
            } else if (fallbackReward != null) {
                for (int i = 0; i < 3; i++) {
                    ItemStack pick = fallbackReward.clone();
                    pick.setAmount(1);
                    chosen.add(pick);
                }
            }
            rewards.addAll(chosen);

            for (int i = 0; i < 3; i++) {
                Location loc = base.clone().add(offsets[i], 0, 0);
                loc.setY(Math.floor(loc.getY()));
                loc.setX(Math.floor(loc.getX()) + 0.5);
                loc.setZ(Math.floor(loc.getZ()) + 0.5);
                blockLocations.add(loc);
                originalBlocks.add(world.getBlockAt(loc).getType());
                world.getBlockAt(loc).setType(blockTypes[i]);

                ItemStack stack = rewards.get(i);
                ItemDisplay display = world.spawn(loc.clone().add(0, 1.2, 0), ItemDisplay.class, entity -> {
                    entity.setItemStack(stack);
                    entity.setBillboard(Display.Billboard.CENTER);
                    entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                    entity.setViewRange(24f);
                    entity.setDisplayWidth(0.8f);
                    entity.setDisplayHeight(0.8f);
                    entity.setInterpolationDuration(4);
                    entity.setTransformation(new Transformation(
                            new Vector3f(0, 0, 0),
                            new Quaternionf(),
                            new Vector3f(1.0f, 1.0f, 1.0f),
                            new Quaternionf()));
                });
                displays.add(display);
            }
            player.sendMessage("§eВыберите один из блоков!");
        }

        private Integer indexOfBlock(Location loc) {
            for (int i = 0; i < blockLocations.size(); i++) {
                Location blockLoc = blockLocations.get(i);
                if (blockLoc.getBlockX() == loc.getBlockX()
                        && blockLoc.getBlockY() == loc.getBlockY()
                        && blockLoc.getBlockZ() == loc.getBlockZ()) {
                    return i;
                }
            }
            return null;
        }

        private ItemStack rewardAt(int index) {
            if (index < 0 || index >= rewards.size()) return fallbackReward;
            return rewards.get(index);
        }

        private void cleanup() {
            World world = base.getWorld();
            if (world != null) {
                for (int i = 0; i < blockLocations.size(); i++) {
                    Location loc = blockLocations.get(i);
                    if (originalBlocks.get(i) != null) {
                        world.getBlockAt(loc).setType(originalBlocks.get(i));
                    }
                }
            }
            blockLocations.clear();
            originalBlocks.clear();
            rewards.clear();
            for (ItemDisplay d : displays) { if (d != null && d.isValid()) d.remove(); }
            displays.clear();
            for (ScheduledTask task : tasks) task.cancel();
            tasks.clear();
        }
    }

    private static double easeInOutCubic(double t) {
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }
}