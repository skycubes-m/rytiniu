package ru.rytiniu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

public final class LootManager implements Listener, InventoryHolder {
    public static final NamespacedKey LOOTBOX_KEY = new NamespacedKey("rytiniu", "lootbox");

    private final RytiniuPlugin plugin;
    private final LootWorldAnimation worldAnimation;
    private final Inventory menu;
    private final Map<UUID, ScheduledTask> animations = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> animationStages = new ConcurrentHashMap<>();
    private final Map<String, List<ItemStack>> candidateCache = new ConcurrentHashMap<>();
    private final Map<UUID, GuiContext> guiContexts = new ConcurrentHashMap<>();
    
    // Алгоритм выпадения (математика из zCrates)
    private final LootAlgorithm algorithm = new LootAlgorithm(LootAlgorithm.Type.PITY);

    public LootManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.worldAnimation = new LootWorldAnimation(plugin);
        menu = Bukkit.createInventory(this, 27, Component.text("✦ Лутбоксы Rytiniu ✦", NamedTextColor.GOLD));
        for (int i = 0; i < menu.getSize(); i++) menu.setItem(i, filler());
        menu.setItem(10, lootBox("sky", "Небесный лутбокс", Material.BREEZE_ROD));
        menu.setItem(12, lootBox("dark", "Тёмный лутбокс", Material.NETHER_STAR));
        menu.setItem(14, lootBox("ancient", "Древний лутбокс", Material.TOTEM_OF_UNDYING));
        menu.setItem(19, animationButton("sky"));
        menu.setItem(21, animationButton("dark"));
        menu.setItem(23, animationButton("ancient"));
        menu.setItem(26, backButton());
        refreshCounters();
    }

    // --- Публичные хелперы для KeyManager / ContractManager ---

    public String boxNamePublic(String id) { return boxName(id); }

    public List<String> knownBoxIds() {
        List<String> ids = new ArrayList<>();
        for (String key : plugin.getConfig().getKeys(false)) {
            if (key.startsWith("loot.boxes.")) {
                String[] parts = key.split("\\.");
                if (parts.length >= 3 && !ids.contains(parts[2])) ids.add(parts[2]);
            }
        }
        if (ids.isEmpty()) ids.addAll(List.of("sky", "dark", "ancient"));
        return ids;
    }

    public boolean requiresKey(String boxId) {
        return plugin.getConfig().getBoolean("loot.require-key." + boxId, false);
    }

    /** Выдать лутбокс игроку (для наград контрактов). */
    public void giveLootBoxPublic(Player player, String boxId) {
        ItemStack box = lootBox(boxId, boxName(boxId), boxMaterial(boxId));
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(box);
        overflow.values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
    }

    /** Открыть лутбокс по boxId (из команды /lootbox, после проверки ключа). */
    public void openBoxFromCommand(Player player, String boxId) {
        if (animations.containsKey(player.getUniqueId())
                || worldAnimation.isPlaying(player.getUniqueId())
                || guiContexts.containsKey(player.getUniqueId())) {
            player.sendMessage("§cЛутбокс уже открывается.");
            return;
        }
        
        // Увеличиваем историю открытий для Pity
        int history = plugin.getConfig().getInt("loot.history." + player.getUniqueId(), 0);
        ItemStack reward = roll(boxId, history);
        
        if (reward == null) {
            player.sendMessage("§cВ этом лутбоксе нет предметов.");
            return;
        }
        ItemStack boxSnapshot = lootBox(boxId, boxName(boxId), boxMaterial(boxId));
        boolean isOffHand = false;

        if (plugin.getConfig().getBoolean("loot.world-animation.enabled", true)) {
            List<ItemStack> candidates = createCandidates(boxId);
            LootWorldAnimation.Style style = getWorldStyle(boxId);
            boolean started;
            if (style == LootWorldAnimation.Style.CARDS) {
                started = worldAnimation.startCards(player, boxSnapshot, reward, candidates,
                        chosen -> finishOpening(player, boxSnapshot, chosen),
                        () -> {});
            } else {
                started = worldAnimation.start(player, boxId, boxSnapshot, reward, candidates, isOffHand,
                        style,
                        () -> finishOpening(player, boxSnapshot, reward),
                        () -> {});
            }
            if (started) return;
        }
        guiContexts.put(player.getUniqueId(), new GuiContext(boxSnapshot, isOffHand));
        switch (getAnimation(boxId)) {
            case WHEEL -> openWheelAnimation(player, boxId, boxSnapshot, isOffHand, reward);
            case CARDS -> openCardsAnimation(player, boxId, boxSnapshot, isOffHand, reward);
            case WORLD -> openWorldAnimation(player, boxSnapshot, isOffHand, reward);
        }
    }

    // --- Стандартное меню лутбоксов (админ) ---

    public void open(Player player) {
        refresh();
        refreshCounters();
        player.openInventory(menu);
    }

    public void shutdownWorldAnimations() {
        worldAnimation.abortAll();
    }

    private void cycleAnimation(Player player, String boxId) {
        LootAnimation animation = getAnimation(boxId);
        LootAnimation next = switch (animation) {
            case WHEEL -> LootAnimation.CARDS;
            case CARDS -> LootAnimation.WORLD;
            case WORLD -> LootAnimation.WHEEL;
        };
        plugin.getConfig().set("loot.animation." + boxId, next.name());
        plugin.saveConfig();
        refresh();
        player.sendMessage("§6GUI-анимация лутбокса «" + boxName(boxId) + "»: §f" + next.displayName());
    }

    private LootAnimation getAnimation(String boxId) {
        return LootAnimation.fromId(plugin.getConfig().getString(
                "loot.animation." + boxId, LootAnimation.WHEEL.name()));
    }

    private void cycleWorldStyle(Player player, String boxId) {
        LootWorldAnimation.Style current = getWorldStyle(boxId);
        LootWorldAnimation.Style next = switch (current) {
            case ORBIT -> LootWorldAnimation.Style.SPIRAL;
            case SPIRAL -> LootWorldAnimation.Style.VORTEX;
            case VORTEX -> LootWorldAnimation.Style.PULSE;
            case PULSE -> LootWorldAnimation.Style.RISE;
            case RISE -> LootWorldAnimation.Style.CONSTELLATION;
            case CONSTELLATION -> LootWorldAnimation.Style.CARDS;
            case CARDS -> LootWorldAnimation.Style.CINEMATIC;
            case CINEMATIC -> LootWorldAnimation.Style.ORBIT;
        };
        plugin.getConfig().set("loot.world-animation.styles." + boxId, next.name());
        plugin.saveConfig();
        refresh();
        player.sendMessage("§6Мир-анимация лутбокса «" + boxName(boxId) + "»: §f" + next.name());
    }

    private LootWorldAnimation.Style getWorldStyle(String boxId) {
        String raw = plugin.getConfig().getString(
                "loot.world-animation.styles." + boxId, "ORBIT");
        try {
            return LootWorldAnimation.Style.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return LootWorldAnimation.Style.ORBIT;
        }
    }

    private ItemStack animationButton(String boxId) {
        LootAnimation gui = getAnimation(boxId);
        LootWorldAnimation.Style world = getWorldStyle(boxId);
        boolean requireKey = requiresKey(boxId);
        ItemStack item = new ItemStack(Material.REPEATER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text("Анимация: " + world.name() + " / " + gui.displayName(),
                    NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Лутбокс: " + boxName(boxId), NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Требует ключ: " + (requireKey ? "да" : "нет"),
                            requireKey ? NamedTextColor.GOLD : NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Мир: " + world.name(), NamedTextColor.AQUA)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("GUI (fallback): " + gui.displayName(), NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("▶ ЛКМ — сменить мир-стиль", NamedTextColor.GREEN)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("▶ Shift+ЛКМ — сменить GUI-анимацию", NamedTextColor.YELLOW)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            item.setItemMeta(meta);
        }
        return item;
    }

    @Override
    public @NotNull Inventory getInventory() { return menu; }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() != this) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            player.sendMessage("§cНедостаточно прав.");
            return;
        }
        switch (event.getRawSlot()) {
            case 10 -> openOrGiveBox(player, event, "sky");
            case 12 -> openOrGiveBox(player, event, "dark");
            case 14 -> openOrGiveBox(player, event, "ancient");
            case 19 -> { if (event.isShiftClick()) cycleAnimation(player, "sky"); else cycleWorldStyle(player, "sky"); }
            case 21 -> { if (event.isShiftClick()) cycleAnimation(player, "dark"); else cycleWorldStyle(player, "dark"); }
            case 23 -> { if (event.isShiftClick()) cycleAnimation(player, "ancient"); else cycleWorldStyle(player, "ancient"); }
            case 26 -> plugin.getAdminMenu().openMain(player);
        }
    }

    @EventHandler
    public void onEditorClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof LootEditorHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return;

        int slot = event.getRawSlot();
        if (slot == 53) { player.openInventory(menu); return; }
        if (slot < 0 || slot >= 45) return;

        List<LootEntry> entries = getLootEntries(holder.boxId);
        ItemStack cursor = event.getCursor();
        if (cursor != null && !cursor.getType().isAir()) {
            if (slot < entries.size()) {
                LootEntry previous = entries.get(slot);
                entries.set(slot, new LootEntry(cursor.clone(), previous.weight(), rarityFromItem(cursor)));
            } else if (slot == entries.size() && entries.size() < 45) {
                entries.add(new LootEntry(cursor.clone(), 10, rarityFromItem(cursor)));
            } else {
                player.sendMessage("§cДобавляйте награды в первый свободный слот.");
                return;
            }
            event.getView().setCursor(new ItemStack(Material.AIR));
            saveLootEntries(holder.boxId, entries);
            refreshLootEditor(holder);
            return;
        }

        if (slot >= entries.size()) return;
        if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
            entries.remove(slot);
            saveLootEntries(holder.boxId, entries);
            refreshLootEditor(holder);
            return;
        }

        LootEntry entry = entries.get(slot);
        int step = event.isShiftClick() ? 5 : 1;
        int weight = switch (event.getClick()) {
            case LEFT, SHIFT_LEFT -> Math.max(0, entry.weight() - step);
            case RIGHT, SHIFT_RIGHT -> Math.min(10_000, entry.weight() + step);
            default -> entry.weight();
        };
        if (weight == entry.weight()) return;
        entries.set(slot, new LootEntry(entry.item(), weight, entry.rarity()));
        saveLootEntries(holder.boxId, entries);
        refreshLootEditor(holder);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() == this
                || event.getView().getTopInventory().getHolder() instanceof LootEditorHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        ScheduledTask task = animations.remove(id);
        if (task != null) { try { task.cancel(); } catch (Throwable ignored) {} }
        animationStages.remove(id);
        GuiContext ctx = guiContexts.remove(id);
        if (ctx != null) returnLootBox(event.getPlayer(), ctx.boxSnapshot);
        worldAnimation.abortAll(event.getPlayer());
    }

    @EventHandler
    public void onLootBoxUse(PlayerInteractEvent event) {
        plugin.getErrorLogManager().runItemAction(event.getItem(), "lootbox_open",
                event.getPlayer(), () -> handleLootBoxUse(event));
    }

    private void handleLootBoxUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        String boxId = meta.getPersistentDataContainer().get(LOOTBOX_KEY, PersistentDataType.STRING);
        if (boxId == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (animations.containsKey(player.getUniqueId()) || worldAnimation.isPlaying(player.getUniqueId())
                || guiContexts.containsKey(player.getUniqueId())) {
            player.sendMessage("§cЛутбокс уже открывается.");
            return;
        }

        if (requiresKey(boxId)) {
            plugin.getKeyManager().attemptOpen(player, boxId);
            return;
        }

        int history = plugin.getConfig().getInt("loot.history." + player.getUniqueId(), 0);
        ItemStack reward = roll(boxId, history);
        
        if (reward == null) {
            player.sendMessage("§cВ этом лутбоксе нет предметов.");
            return;
        }
        ItemStack boxSnapshot = item.clone();
        boolean isOffHand = event.getHand() == EquipmentSlot.OFF_HAND;

        if (!findAndConsumeLootBox(player, boxSnapshot, isOffHand)) {
            player.sendMessage("§cЛутбокс не найден в инвентаре.");
            return;
        }

        if (plugin.getConfig().getBoolean("loot.world-animation.enabled", true)) {
            List<ItemStack> candidates = createCandidates(boxId);
            LootWorldAnimation.Style style = getWorldStyle(boxId);
            boolean started;
            if (style == LootWorldAnimation.Style.CARDS) {
                started = worldAnimation.startCards(player, boxSnapshot, reward, candidates,
                        chosen -> finishOpening(player, boxSnapshot, chosen),
                        () -> returnLootBox(player, boxSnapshot));
            } else {
                started = worldAnimation.start(player, boxId, boxSnapshot, reward, candidates, isOffHand,
                        style,
                        () -> finishOpening(player, boxSnapshot, reward),
                        () -> returnLootBox(player, boxSnapshot));
            }
            if (started) return;
            returnLootBox(player, boxSnapshot);
        }

        guiContexts.put(player.getUniqueId(), new GuiContext(boxSnapshot, isOffHand));
        switch (getAnimation(boxId)) {
            case WHEEL -> openWheelAnimation(player, boxId, boxSnapshot, isOffHand, reward);
            case CARDS -> openCardsAnimation(player, boxId, boxSnapshot, isOffHand, reward);
            case WORLD -> openWorldAnimation(player, boxSnapshot, isOffHand, reward);
        }
    }

    @EventHandler
    public void onAnimationClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof LootAnimationHolder)) return;
        event.setCancelled(true);
    }

    @EventHandler
    public void onAnimationClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof LootAnimationHolder)) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        ScheduledTask task = animations.remove(player.getUniqueId());
        if (task != null) task.cancel();
        animationStages.remove(player.getUniqueId());
        GuiContext ctx = guiContexts.remove(player.getUniqueId());
        if (ctx != null) returnLootBox(player, ctx.boxSnapshot);
    }

    private void openWheelAnimation(Player player, String boxId, ItemStack boxSnapshot,
                                    boolean isOffHand, ItemStack reward) {
        LootAnimationHolder holder = new LootAnimationHolder();
        Inventory animation = Bukkit.createInventory(holder, 27,
                Component.text("✦ Открытие лутбокса ✦", NamedTextColor.GOLD));
        holder.inventory = animation;
        for (int slot = 0; slot < animation.getSize(); slot++) animation.setItem(slot, filler());
        ItemStack lock = new ItemStack(Material.NETHER_STAR);
        ItemMeta lockMeta = lock.getItemMeta();
        if (lockMeta != null) {
            lockMeta.itemName(Component.text("Крутится...", NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            lock.setItemMeta(lockMeta);
        }
        for (int slot : new int[]{9, 10, 11, 12, 13, 14, 15, 16, 17}) animation.setItem(slot, lock.clone());
        player.openInventory(animation);
        List<ItemStack> candidates = createCandidates(boxId);
        ItemStack finalReward = reward;
        ScheduledTask[] taskRef = new ScheduledTask[1];
        taskRef[0] = player.getScheduler().runAtFixedRate(plugin, task -> {
            if (!player.isOnline()) { task.cancel(); animations.remove(player.getUniqueId()); return; }
            Integer stageValue = getAndIncrementAnimationStage(player);
            int stage = stageValue == null ? 0 : stageValue;
            if (stage < 42) {
                int offset = stage;
                for (int i = 0; i < 9; i++) {
                    ItemStack candidate = candidates.get((offset + i) % candidates.size()).clone();
                    animation.setItem(9 + i, candidate);
                }
                if (stage % 4 == 0) {
                    player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.2f + stage * 0.008f);
                }
            } else if (stage == 42) {
                for (int i = 0; i < 9; i++) animation.setItem(9 + i, filler());
                animation.setItem(13, finalReward.clone());
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                player.getWorld().spawnParticle(org.bukkit.Particle.TOTEM_OF_UNDYING,
                        player.getLocation().add(0, 1.2, 0), 70, 0.7, 0.8, 0.7, 0.18);
            } else if (stage >= 50) {
                guiContexts.remove(player.getUniqueId());
                finishOpening(player, boxSnapshot, finalReward);
                task.cancel();
                animations.remove(player.getUniqueId());
            }
        }, () -> animations.remove(player.getUniqueId()), 1L, 2L);
        animations.put(player.getUniqueId(), taskRef[0]);
    }

    private void openCardsAnimation(Player player, String boxId, ItemStack boxSnapshot,
                                    boolean isOffHand, ItemStack reward) {
        LootAnimationHolder holder = new LootAnimationHolder();
        Inventory cards = Bukkit.createInventory(holder, 27,
                Component.text("✦ Выбери свою карту ✦", NamedTextColor.LIGHT_PURPLE));
        holder.inventory = cards;
        for (int slot = 0; slot < cards.getSize(); slot++) cards.setItem(slot, filler());
        ItemStack cardBack = new ItemStack(Material.MAGENTA_STAINED_GLASS_PANE);
        ItemMeta cardMeta = cardBack.getItemMeta();
        if (cardMeta != null) {
            cardMeta.itemName(Component.text("?", NamedTextColor.LIGHT_PURPLE)
                    .decoration(TextDecoration.ITALIC, false));
            cardBack.setItemMeta(cardMeta);
        }
        cards.setItem(10, cardBack);
        cards.setItem(13, cardBack);
        cards.setItem(16, cardBack);
        player.openInventory(cards);
        List<ItemStack> candidates = createCandidates(boxId);
        ScheduledTask[] taskRef = new ScheduledTask[1];
        taskRef[0] = player.getScheduler().runAtFixedRate(plugin, task -> {
            if (!player.isOnline()) {
                task.cancel(); animations.remove(player.getUniqueId()); animationStages.remove(player.getUniqueId()); return;
            }
            int stage = getAndIncrementAnimationStage(player);
            if (stage < 8) {
                int offset = stage;
                cards.setItem(10, candidates.get(offset % candidates.size()).clone());
                cards.setItem(13, candidates.get((offset + 2) % candidates.size()).clone());
                cards.setItem(16, candidates.get((offset + 4) % candidates.size()).clone());
                if (stage % 2 == 0) player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.5f, 1.4f);
            } else if (stage == 8) {
                cards.setItem(10, cardBack); cards.setItem(13, cardBack); cards.setItem(16, cardBack);
                player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f);
            } else if (stage == 12) {
                cards.setItem(10, filler()); cards.setItem(13, reward.clone()); cards.setItem(16, filler());
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
                player.getWorld().spawnParticle(org.bukkit.Particle.ENCHANT,
                        player.getLocation().add(0, 1.2, 0), 45, 0.6, 0.8, 0.6, 0.12);
            } else if (stage >= 20) {
                guiContexts.remove(player.getUniqueId());
                finishOpening(player, boxSnapshot, reward);
                task.cancel();
                animations.remove(player.getUniqueId());
                animationStages.remove(player.getUniqueId());
            }
        }, () -> { animations.remove(player.getUniqueId()); animationStages.remove(player.getUniqueId()); }, 1L, 2L);
        animations.put(player.getUniqueId(), taskRef[0]);
    }

    private void openWorldAnimation(Player player, ItemStack boxSnapshot,
                                    boolean isOffHand, ItemStack reward) {
        player.closeInventory();
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.6f);
        ScheduledTask[] taskRef = new ScheduledTask[1];
        taskRef[0] = player.getScheduler().runAtFixedRate(plugin, task -> {
            if (!player.isOnline()) {
                task.cancel(); animations.remove(player.getUniqueId()); animationStages.remove(player.getUniqueId()); return;
            }
            int stage = getAndIncrementAnimationStage(player);
            double angle = stage * Math.PI / 8.0;
            double radius = 1.4 + (stage % 8) * 0.12;
            Location center = player.getLocation().add(0, 1.1, 0);
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            player.getWorld().spawnParticle(org.bukkit.Particle.END_ROD,
                    center.clone().add(x, Math.sin(stage * 0.35) * 0.35, z), 2, 0.02, 0.02, 0.02, 0.01);
            if (stage % 8 == 0) player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.55f, 1.0f + stage * 0.02f);
            if (stage == 24) {
                player.getWorld().spawnParticle(org.bukkit.Particle.ENCHANT, center, 50, 0.8, 0.8, 0.8, 0.12);
                player.getWorld().spawnParticle(org.bukkit.Particle.TOTEM_OF_UNDYING, center, 30, 0.5, 0.7, 0.5, 0.15);
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.3f);
            } else if (stage >= 30) {
                guiContexts.remove(player.getUniqueId());
                finishOpening(player, boxSnapshot, reward);
                task.cancel();
                animations.remove(player.getUniqueId());
                animationStages.remove(player.getUniqueId());
            }
        }, () -> { animations.remove(player.getUniqueId()); animationStages.remove(player.getUniqueId()); }, 1L, 2L);
        animations.put(player.getUniqueId(), taskRef[0]);
    }

    // --- НОВАЯ АНИМАЦИЯ: CASCADE (Водопад) ---
    private void openCascadeAnimation(Player player, ItemStack boxSnapshot, ItemStack reward) {
        LootAnimationHolder holder = new LootAnimationHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("✦ Водопад ✦", NamedTextColor.GOLD));
        holder.inventory = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, filler());

        ScheduledTask[] taskRef = new ScheduledTask[1];
        taskRef[0] = player.getScheduler().runAtFixedRate(plugin, task -> {
            if (!player.isOnline()) { task.cancel(); animations.remove(player.getUniqueId()); return; }
            Integer stageObj = getAndIncrementAnimationStage(player);
            int s = stageObj == null ? 0 : stageObj;

            if (s < 9) {
                inv.setItem(s, reward.clone());
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.0f + s * 0.1f);
            } else if (s < 18) {
                int slot = 9 + (s - 9);
                inv.setItem(slot, reward.clone());
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.2f + (s - 9) * 0.05f);
            } else if (s < 27) {
                int slot = 18 + (s - 18);
                inv.setItem(slot, reward.clone());
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.4f + (s - 18) * 0.05f);
            } else if (s >= 30) {
                for (int i = 0; i < 27; i++) inv.setItem(i, filler());
                inv.setItem(13, reward.clone());
                inv.setItem(12, new ItemStack(Material.LIME_STAINED_GLASS_PANE));
                inv.setItem(14, new ItemStack(Material.LIME_STAINED_GLASS_PANE));
                
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                task.cancel();
                finishOpening(player, boxSnapshot, reward);
            }
        }, 1L, 2L);
        animations.put(player.getUniqueId(), taskRef[0]);
    }

    private Integer getAndIncrementAnimationStage(Player player) {
        return animationStages.compute(player.getUniqueId(), (id, old) -> {
            int next = old == null ? 0 : old + 1;
            if (next >= 51) animationStages.remove(id);
            return next;
        });
    }

    private void finishOpening(Player player, ItemStack boxSnapshot, ItemStack reward) {
        if (!hasInventorySpace(player, reward)) {
            player.sendMessage("§cНедостаточно места в инвентаре. Лутбокс не открыт, лутбокс возвращён.");
            returnLootBox(player, boxSnapshot);
            player.closeInventory();
            return;
        }
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(reward);
        if (!overflow.isEmpty()) {
            overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
        }

        ItemRarity rarity = getRarity(reward);
        String rewardName = getRewardName(reward);
        incrementOpened(player);
        incrementRarity(player, rarity);

        // --- ОБНОВЛЕНИЕ ИСТОРИИ ДЛЯ PITY ---
        int currentHistory = plugin.getConfig().getInt("loot.history." + player.getUniqueId(), 0);
        if (rarity.ordinal() >= ItemRarity.RARE.ordinal()) {
            plugin.getConfig().set("loot.history." + player.getUniqueId(), 0); // Сброс при удаче
        } else {
            plugin.getConfig().set("loot.history." + player.getUniqueId(), currentHistory + 1); // Растёт при неудаче
        }
        plugin.saveConfigAsync();

        player.closeInventory();
        player.sendMessage("§6Лутбокс открыт! Выпало: " + rarity.color() + " [" + rarity.displayName() + "] " + rewardName);
        if (rarity == ItemRarity.EPIC || rarity == ItemRarity.LEGENDARY) {
            Component announcement = Component.text("✦ ", NamedTextColor.GOLD)
                    .append(Component.text(player.getName(), NamedTextColor.WHITE))
                    .append(Component.text(" получил редкий предмет: ", NamedTextColor.GRAY))
                    .append(Component.text(rewardName, rarity.color()));
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> Bukkit.broadcast(announcement));
        }
    }

    private void returnLootBox(Player player, ItemStack boxSnapshot) {
        if (boxSnapshot == null || boxSnapshot.getType().isAir()) return;
        Map<Integer, ItemStack> returned = player.getInventory().addItem(boxSnapshot.clone());
        returned.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
    }

    private boolean findAndConsumeLootBox(Player player, ItemStack boxSnapshot, boolean isOffHand) {
        ItemStack handItem = isOffHand
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (handItem != null && handItem.isSimilar(boxSnapshot)) {
            if (handItem.getAmount() > 1) handItem.setAmount(handItem.getAmount() - 1);
            else if (isOffHand) player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
            else player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            return true;
        }

        boolean otherOffHand = !isOffHand;
        ItemStack otherHandItem = otherOffHand
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (otherHandItem != null && otherHandItem.isSimilar(boxSnapshot)) {
            if (otherHandItem.getAmount() > 1) otherHandItem.setAmount(otherHandItem.getAmount() - 1);
            else if (otherOffHand) player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
            else player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            return true;
        }

        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType().isAir() || !stack.isSimilar(boxSnapshot)) continue;
            if (stack.getAmount() > 1) stack.setAmount(stack.getAmount() - 1);
            else player.getInventory().setItem(i, new ItemStack(Material.AIR));
            return true;
        }
        return false;
    }

    private ItemRarity getRarity(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return ItemRarity.COMMON;
        String rarityId = meta.getPersistentDataContainer().get(AdminMenu.ITEM_RARITY_KEY, PersistentDataType.STRING);
        return rarityId == null ? ItemRarity.COMMON : ItemRarity.fromId(rarityId);
    }

    private ItemRarity rarityFromItem(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return ItemRarity.COMMON;
        String rarityId = meta.getPersistentDataContainer().get(AdminMenu.ITEM_RARITY_KEY, PersistentDataType.STRING);
        return rarityId == null ? ItemRarity.COMMON : ItemRarity.fromId(rarityId);
    }

    private String getRewardName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasItemName()) {
            return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(meta.itemName());
        }
        return item.getType().toString();
    }

    private boolean hasInventorySpace(Player player, ItemStack reward) {
        int remaining = reward.getAmount();
        for (ItemStack existing : player.getInventory().getStorageContents()) {
            if (existing == null || existing.getType().isAir()) remaining -= Math.min(remaining, reward.getMaxStackSize());
            else if (existing.isSimilar(reward) && existing.getAmount() < existing.getMaxStackSize())
                remaining -= Math.min(remaining, existing.getMaxStackSize() - existing.getAmount());
            if (remaining <= 0) return true;
        }
        return remaining <= 0;
    }

    private void giveLootBox(Player player, String boxId) {
        ItemStack box = lootBox(boxId, boxName(boxId), boxMaterial(boxId));
        if (player.getInventory().addItem(box).isEmpty()) player.sendMessage("§aЛутбокс добавлен в инвентарь.");
        else player.sendMessage("§cИнвентарь заполнен.");
    }

    private ItemStack lootBox(String id, String name, Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("ПКМ — открыть лутбокс", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("ЛКМ в меню — получить лутбокс", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("ПКМ в меню — настроить награды и шансы", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("Внутри: предметы со своей редкостью", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(LOOTBOX_KEY, PersistentDataType.STRING, id);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack roll(String boxId, int history) {
        List<LootEntry> entries = getLootEntries(boxId);
        LootEntry entry = algorithm.roll(entries, history);
        if (entry == null) return null;
        return withRarity(entry.item(), entry.rarity());
    }

    private ItemStack withRarity(ItemStack item, ItemRarity rarity) {
        ItemStack copy = item.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta == null) return copy;
        meta.getPersistentDataContainer().set(AdminMenu.ITEM_RARITY_KEY, PersistentDataType.STRING, rarity.name());
        List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(Component.text("Редкость: " + rarity.displayName(), rarity.color()).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        copy.setItemMeta(meta);
        return copy;
    }

    private void incrementOpened(Player player) {
        String path = "loot.opened." + player.getUniqueId();
        plugin.getConfig().set(path, plugin.getConfig().getInt(path) + 1);
    }

    private void incrementRarity(Player player, ItemRarity rarity) {
        String path = "loot.rarity." + player.getUniqueId() + "." + rarity.name().toLowerCase(Locale.ROOT);
        plugin.getConfig().set(path, plugin.getConfig().getInt(path) + 1);
        plugin.saveConfigAsync();
    }

    private void refreshCounters() {
        menu.setItem(16, counterItem("Открыто лутбоксов", "loot.opened"));
        menu.setItem(17, counterItem("Эпические предметы", "loot.rarity", "epic"));
        menu.setItem(18, counterItem("Легендарные предметы", "loot.rarity", "legendary"));
    }

    private void refresh() {
        menu.setItem(19, animationButton("sky"));
        menu.setItem(21, animationButton("dark"));
        menu.setItem(23, animationButton("ancient"));
        refreshCounters();
    }

    private ItemStack counterItem(String title, String pathPrefix) { return counterItem(title, pathPrefix, null); }

    private ItemStack counterItem(String title, String pathPrefix, String raritySuffix) {
        int value = 0;
        for (String key : new ArrayList<>(plugin.getConfig().getKeys(true))) {
            if (key.startsWith(pathPrefix + ".") && (raritySuffix == null || key.endsWith("." + raritySuffix)))
                value += plugin.getConfig().getInt(key);
        }
        ItemStack item = new ItemStack(Material.COMPARATOR);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(title, NamedTextColor.YELLOW));
            meta.lore(List.of(Component.text("Текущий серверный счётчик", NamedTextColor.GRAY),
                    Component.text("Значение: " + value, NamedTextColor.AQUA)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack filler() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) meta.itemName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack backButton() {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) meta.itemName(Component.text("Назад", NamedTextColor.YELLOW));
        item.setItemMeta(meta);
        return item;
    }

    private String boxName(String id) {
        return switch (id) { case "dark" -> "Тёмный лутбокс"; case "ancient" -> "Древний лутбокс"; default -> "Небесный лутбокс"; };
    }

    private Material boxMaterial(String id) {
        return switch (id) { case "dark" -> Material.NETHER_STAR; case "ancient" -> Material.TOTEM_OF_UNDYING; default -> Material.BREEZE_ROD; };
    }

    private List<ItemStack> createCandidates(String boxId) {
        return candidateCache.computeIfAbsent(boxId, id -> {
            List<LootEntry> entries = getLootEntries(id);
            List<ItemStack> candidates = new ArrayList<>();
            for (LootEntry entry : entries) if (entry.weight() > 0) candidates.add(withRarity(entry.item(), entry.rarity()));
            return candidates;
        });
    }

    private List<LootEntry> defaultLoot(String boxId) {
        return switch (boxId) {
            case "sky" -> List.of(
                    new LootEntry(AdminMenu.createWindBlade(false), 55, ItemRarity.COMMON),
                    new LootEntry(AdminMenu.createBottleOfWind(false), 12, ItemRarity.UNCOMMON),
                    new LootEntry(AdminMenu.createVortexMace(false), 25, ItemRarity.RARE),
                    new LootEntry(AdminMenu.createPhoenixFeather(false), 7, ItemRarity.EPIC),
                    new LootEntry(AdminMenu.createGravityMace(false), 1, ItemRarity.LEGENDARY));
            case "dark" -> List.of(
                    new LootEntry(AdminMenu.createDarkOrb(false), 55, ItemRarity.COMMON),
                    new LootEntry(AdminMenu.createFrostOrb(false), 12, ItemRarity.UNCOMMON),
                    new LootEntry(AdminMenu.createSingularityOrb(false), 25, ItemRarity.RARE),
                    new LootEntry(UtilityItems.createMinerScanner(false), 7, ItemRarity.EPIC),
                    new LootEntry(AdminMenu.createDevourerBlade(false), 1, ItemRarity.LEGENDARY));
            case "ancient" -> List.of(
                    new LootEntry(AdminMenu.createHunterEye(false), 55, ItemRarity.COMMON),
                    new LootEntry(AdminMenu.createLifeSeed(false), 12, ItemRarity.UNCOMMON),
                    new LootEntry(AdminMenu.createAuroraTotem(false), 25, ItemRarity.RARE),
                    new LootEntry(AdminMenu.createBerserkerHeart(false), 7, ItemRarity.EPIC),
                    new LootEntry(AdminMenu.createRiftSigil(false), 1, ItemRarity.LEGENDARY));
            default -> new ArrayList<>();
        };
    }

    private List<LootEntry> getLootEntries(String boxId) {
        String path = "loot.boxes." + boxId + ".items";
        if (!plugin.getConfig().contains(path)) return new ArrayList<>(defaultLoot(boxId));
        List<LootEntry> entries = new ArrayList<>();
        for (Map<?, ?> raw : plugin.getConfig().getMapList(path)) {
            Object itemValue = raw.get("item");
            if (!(itemValue instanceof ItemStack item) || item.getType().isAir()) continue;
            Object weightValue = raw.get("weight");
            int weight = weightValue instanceof Number number ? Math.max(0, Math.min(10_000, number.intValue())) : 10;
            Object rarityValue = raw.get("rarity");
            ItemRarity rarity = rarityValue instanceof String rarityId ? ItemRarity.fromId(rarityId) : rarityFromItem(item);
            entries.add(new LootEntry(item.clone(), weight, rarity));
            if (entries.size() == 45) break;
        }
        return entries;
    }

    private void saveLootEntries(String boxId, List<LootEntry> entries) {
        List<Map<String, Object>> serialized = new ArrayList<>(entries.size());
        for (LootEntry entry : entries) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("item", entry.item());
            values.put("weight", entry.weight());
            values.put("rarity", entry.rarity().name());
            serialized.add(values);
        }
        plugin.getConfig().set("loot.boxes." + boxId + ".items", serialized);
        plugin.saveConfigAsync();
        candidateCache.remove(boxId);
    }

    private void openOrGiveBox(Player player, InventoryClickEvent event, String boxId) {
        if (event.isRightClick()) openLootEditor(player, boxId);
        else giveLootBox(player, boxId);
    }

    private void openLootEditor(Player player, String boxId) {
        LootEditorHolder holder = new LootEditorHolder(boxId);
        Inventory editor = Bukkit.createInventory(holder, 54, Component.text("Лут: " + boxName(boxId), NamedTextColor.GOLD));
        holder.inventory = editor;
        refreshLootEditor(holder);
        player.openInventory(editor);
    }

    private void refreshLootEditor(LootEditorHolder holder) {
        Inventory editor = holder.inventory;
        List<LootEntry> entries = getLootEntries(holder.boxId);
        int totalWeight = entries.stream().mapToInt(LootEntry::weight).sum();
        for (int slot = 0; slot < 45; slot++)
            editor.setItem(slot, slot < entries.size() ? lootEditorItem(entries.get(slot), totalWeight) : filler());
        editor.setItem(45, editorInfo());
        editor.setItem(49, editorTotal(entries, totalWeight));
        editor.setItem(53, backButton());
    }

    private ItemStack lootEditorItem(LootEntry entry, int totalWeight) {
        ItemStack display = entry.item().clone();
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            if (!lore.isEmpty()) lore.add(Component.empty());
            double chance = totalWeight == 0 ? 0 : entry.weight() * 100.0 / totalWeight;
            lore.add(Component.text("Шанс: " + String.format(Locale.ROOT, "%.1f", chance)
                    + "% (вес " + entry.weight() + ")", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("ЛКМ/ПКМ: −/+1 | Shift: −/+5", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Q: удалить | Предмет на курсоре: заменить", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack editorInfo() {
        ItemStack item = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text("Управление наградами", NamedTextColor.YELLOW));
            meta.lore(List.of(
                    Component.text("Положите предмет на курсор и кликните", NamedTextColor.GRAY),
                    Component.text("по награде или первому пустому слоту.", NamedTextColor.GRAY),
                    Component.text("Нажмите Q, чтобы удалить награду.", NamedTextColor.GRAY),
                    Component.text("Вес влияет на относительную вероятность.", NamedTextColor.AQUA)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack editorTotal(List<LootEntry> entries, int totalWeight) {
        ItemStack item = new ItemStack(Material.COMPARATOR);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text("Наград: " + entries.size() + " | Суммарный вес: " + totalWeight, NamedTextColor.GREEN));
            meta.lore(List.of(Component.text("Шансы отдельных предметов нормируются по сумме весов.", NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private static final class LootAnimationHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    private enum LootAnimation {
        WHEEL("Колесо"), CARDS("Карты"), WORLD("Мир");
        private final String displayName;
        LootAnimation(String displayName) { this.displayName = displayName; }
        String displayName() { return displayName; }
        static LootAnimation fromId(String id) {
            try { return valueOf(id.toUpperCase(Locale.ROOT)); } catch (Exception ignored) { return WHEEL; }
        }
    }

    private static final class LootEditorHolder implements InventoryHolder {
        private final String boxId;
        private Inventory inventory;
        private LootEditorHolder(String boxId) { this.boxId = boxId; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    private record GuiContext(ItemStack boxSnapshot, boolean isOffHand) {}

    private record LootEntry(ItemStack item, int weight, ItemRarity rarity) {}
}