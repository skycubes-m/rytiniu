package ru.rytiniu;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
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
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

/**
 * Ежедневные контракты.
 * <p>Прогресс хранится в памяти и сохраняется в {@code contracts-playerdata.yml}.
 * Поддерживает {@code settings.show-all}: если true — показывает все контракты,
 * но забрать можно только {@code max-contracts-per-day}.</p>
 * <p>Отключение: {@code contracts.enabled: false} в config.yml.</p>
 */
public final class ContractManager implements Listener {
    private final RytiniuPlugin plugin;
    private final File contractsFile;
    private final File playerDataFile;
    private final Map<String, ContractDef> contracts = new LinkedHashMap<>();
    private final Map<UUID, PlayerProgress> progress = new ConcurrentHashMap<>();
    private int maxPerDay = 3;
    private boolean showAll = true;

    private static final Map<String, String> MATERIAL_RU = new LinkedHashMap<>();
    private static final Map<String, String> MOB_RU = new LinkedHashMap<>();
    private static final Map<String, String> TYPE_RU = new LinkedHashMap<>();

    static {
        // Материалы (блоки/предметы/культуры)
        MATERIAL_RU.put("STONE", "камня");
        MATERIAL_RU.put("COBBLESTONE", "булыжника");
        MATERIAL_RU.put("IRON_ORE", "железной руды");
        MATERIAL_RU.put("DEEPSLATE_IRON_ORE", "глубинной железной руды");
        MATERIAL_RU.put("DIAMOND_ORE", "алмазной руды");
        MATERIAL_RU.put("DEEPSLATE_DIAMOND_ORE", "глубинной алмазной руды");
        MATERIAL_RU.put("IRON_INGOT", "железных слитков");
        MATERIAL_RU.put("WHEAT", "пшеницы");
        MATERIAL_RU.put("CARROTS", "моркови");
        MATERIAL_RU.put("POTATOES", "картофеля");
        MATERIAL_RU.put("BEETROOTS", "свёклы");
        MATERIAL_RU.put("WHEAT_SEEDS", "семян пшеницы");
        MATERIAL_RU.put("STICK", "палок");
        MATERIAL_RU.put("TORCH", "факелов");
        MATERIAL_RU.put("COOKED_BEEF", "стейков");
        MATERIAL_RU.put("OAK_LOG", "дубовых брёвен");
        MATERIAL_RU.put("SPRUCE_LOG", "еловых брёвен");
        MATERIAL_RU.put("BIRCH_LOG", "берёзовых брёвен");
        // Мобы
        MOB_RU.put("ZOMBIE", "зомби");
        MOB_RU.put("SKELETON", "скелетов");
        MOB_RU.put("CREEPER", "криперов");
        MOB_RU.put("SPIDER", "пауков");
        MOB_RU.put("ENDERMAN", "эндерменов");
        MOB_RU.put("ANY", "любых мобов");
        // Типы заданий
        TYPE_RU.put("break_block", "Сломать");
        TYPE_RU.put("place_block", "Поставить");
        TYPE_RU.put("kill_mob", "Убить");
        TYPE_RU.put("kill_player", "Убить игроков");
        TYPE_RU.put("craft_item", "Скрафтить");
        TYPE_RU.put("smelt_item", "Переплавить");
        TYPE_RU.put("collect_item", "Собрать");
        TYPE_RU.put("fish", "Поймать рыбу");
        TYPE_RU.put("breed", "Развести животных");
        TYPE_RU.put("tame", "Приручить");
        TYPE_RU.put("shear", "Постричь");
        TYPE_RU.put("plant", "Посадить");
        TYPE_RU.put("harvest", "Собрать урожай");
        TYPE_RU.put("eat", "Съесть");
        TYPE_RU.put("drink", "Выпить");
        TYPE_RU.put("enchant", "Зачаровать");
        TYPE_RU.put("trade", "Сделки с жителями");
        TYPE_RU.put("move", "Пройти блоков");
        TYPE_RU.put("jump", "Прыгнуть");
        TYPE_RU.put("sprint", "Пробежать");
        TYPE_RU.put("sneak", "Просидеть в присяде");
        TYPE_RU.put("damage_deal", "Нанести урон");
        TYPE_RU.put("damage_take", "Получить урон");
        TYPE_RU.put("open_lootbox", "Открыть лутбоксов");
        TYPE_RU.put("use_item", "Использовать предмет");
    }

    public ContractManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.contractsFile = new File(plugin.getDataFolder(), "contracts.yml");
        this.playerDataFile = new File(plugin.getDataFolder(), "contracts-playerdata.yml");
        if (!contractsFile.exists()) plugin.saveResource("contracts.yml", false);
        reload();
    }

    public void reload() {
        contracts.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(contractsFile);
        maxPerDay = yaml.getInt("settings.max-contracts-per-day", 3);
        showAll = yaml.getBoolean("settings.show-all", true);
        ConfigurationSection root = yaml.getConfigurationSection("contracts");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) continue;
                try {
                    String type = s.getString("type", "break_block").toLowerCase(Locale.ROOT);
                    String extra = s.getString("extra", "");
                    long target = s.getLong("target", 10);
                    String name = s.getString("name", id);
                    Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
                    if (icon == null) icon = Material.PAPER;
                    String category = s.getString("category", "misc");
                    int weight = s.getInt("weight", 10);
                    List<Reward> rewards = readRewards(s.getMapList("rewards"));
                    contracts.put(id, new ContractDef(id, name, type, extra, target, icon, category, weight, rewards));
                } catch (Exception ex) {
                    plugin.getLogger().warning("ContractManager: bad contract '" + id + "': " + ex.getMessage());
                }
            }
        }
        plugin.getLogger().info("ContractManager: loaded " + contracts.size() + " contracts (show-all=" + showAll + ")");
        loadPlayerData();
    }

    private List<Reward> readRewards(List<Map<?, ?>> rawList) {
        List<Reward> result = new ArrayList<>();
        for (Map<?, ?> raw : rawList) {
            String type = String.valueOf(raw.get("type")).toLowerCase(Locale.ROOT);
            result.add(new Reward(type, raw));
        }
        return result;
    }

    // --- Меню ---

    public void open(Player player) {
        // Проверка на отключение контрактов
        if (!plugin.getConfig().getBoolean("contracts.enabled", true)) {
            player.sendMessage("§cКонтракты временно отключены.");
            return;
        }

        ensureDay(player);
        PlayerProgress prog = progress.computeIfAbsent(player.getUniqueId(), k -> new PlayerProgress());
        List<String> visibleIds;
        if (showAll) visibleIds = new ArrayList<>(contracts.keySet());
        else {
            if (prog.dailyIds.isEmpty() && !contracts.isEmpty()) {
                prog.dailyIds = pickDailyContracts();
                savePlayerDataAsync();
            }
            visibleIds = new ArrayList<>(prog.dailyIds);
        }
        ContractHolder holder = new ContractHolder();
        int size = Math.max(27, Math.min(54, ((visibleIds.size() + 8) / 9 + 2) * 9));
        Inventory inv = Bukkit.createInventory(holder, size,
                Component.text("✦ Ежедневные контракты ✦", NamedTextColor.GOLD));
        holder.inventory = inv;
        ItemStack filler = filler();
        for (int i = 0; i < size; i++) inv.setItem(i, filler);
        int slot = 10;
        for (String contractId : visibleIds) {
            if (slot >= size - 9) break;
            ContractDef def = contracts.get(contractId);
            if (def == null) continue;
            inv.setItem(slot, createContractIcon(def, prog));
            holder.slots.put(slot, contractId);
            slot++;
            if ((slot % 9) == 8) slot += 2;
        }
        inv.setItem(size - 5, dailyLimitItem(prog));
        player.openInventory(inv);
    }

    private ItemStack createContractIcon(ContractDef def, PlayerProgress prog) {
        long current = prog.getProgress(def.id());
        boolean claimed = prog.claimed.contains(def.id());
        boolean complete = current >= def.target();
        ItemStack item = new ItemStack(def.icon());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(def.name(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Тип: " + TYPE_RU.getOrDefault(def.type(), def.type()), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Цель: " + formatGoal(def), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Прогресс: " + Math.min(current, def.target()) + " / " + def.target(),
                complete ? NamedTextColor.GREEN : NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("Награды:", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        for (Reward reward : def.rewards()) {
            lore.add(Component.text(" • " + reward.describe(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.empty());
        if (claimed) lore.add(Component.text("✔ Уже получено сегодня", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        else if (complete) lore.add(Component.text("▶ Нажми, чтобы забрать", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        else lore.add(Component.text("▶ Выполняй задание", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** Русская цель: «256 брёвен», «64 пшеницы», «50 зомби». */
    private String formatGoal(ContractDef def) {
        String target = def.target() + " ";
        String extra = def.extra();
        if (extra == null || extra.isEmpty()) {
            return target + TYPE_RU.getOrDefault(def.type(), def.type()).toLowerCase(Locale.ROOT);
        }
        if (extra.startsWith("#")) {
            return target + "брёвен";
        }
        String rus = MATERIAL_RU.get(extra);
        if (rus == null) rus = MOB_RU.get(extra);
        if (rus == null) rus = extra.toLowerCase(Locale.ROOT).replace('_', ' ');
        return target + rus;
    }

    private ItemStack dailyLimitItem(PlayerProgress prog) {
        ItemStack item = new ItemStack(Material.CLOCK);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text("Дневной лимит", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Получено: " + prog.claimed.size() + " / " + maxPerDay, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                Component.text("Сброс в полночь (МСК)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
        ));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ContractHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        String contractId = holder.slots.get(slot);
        if (contractId == null) return;
        ContractDef def = contracts.get(contractId);
        if (def == null) return;
        tryClaim(player, def);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ContractHolder) event.setCancelled(true);
    }

    private void tryClaim(Player player, ContractDef def) {
        ensureDay(player);
        PlayerProgress prog = progress.get(player.getUniqueId());
        if (prog == null) return;
        if (prog.claimed.contains(def.id())) { player.sendMessage("§7Этот контракт уже получен сегодня."); return; }
        if (prog.getProgress(def.id()) < def.target()) { player.sendMessage("§cКонтракт ещё не выполнен."); return; }
        if (prog.claimed.size() >= maxPerDay) { player.sendMessage("§cДневной лимит достигнут (" + maxPerDay + ")."); return; }
        prog.claimed.add(def.id());
        if (!prog.dailyIds.contains(def.id())) prog.dailyIds.add(def.id());
        giveRewards(player, def.rewards());
        player.sendMessage("§aКонтракт «" + def.name() + "» выполнен!");
        player.closeInventory();
        savePlayerDataAsync();
    }

    private void giveRewards(Player player, List<Reward> rewards) {
        for (Reward reward : rewards) reward.give(plugin, player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) { handle(event.getPlayer(), "break_block", event.getBlock().getType().name(), 1); }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) { handle(event.getPlayer(), "place_block", event.getBlock().getType().name(), 1); }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        handle(killer, "kill_mob", event.getEntityType().name(), 1);
        if (event.getEntity() instanceof Player) handle(killer, "kill_player", "", 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack result = event.getRecipe().getResult();
        handle(player, "craft_item", result.getType().name(), result.getAmount());
    }

    @EventHandler(ignoreCancelled = true)
    public void onSmelt(FurnaceExtractEvent event) { handle(event.getPlayer(), "smelt_item", event.getItemType().name(), event.getItemAmount()); }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        handle(event.getPlayer(), "fish", "", 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        if (!(event.getBreeder() instanceof Player player)) return;
        handle(player, "breed", event.getEntityType().name(), 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTame(EntityTameEvent event) {
        if (!(event.getOwner() instanceof Player player)) return;
        handle(player, "tame", event.getEntityType().name(), 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent event) { handle(event.getPlayer(), "shear", event.getEntity().getType().name(), 1); }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (item.getType().isEdible()) handle(event.getPlayer(), "eat", item.getType().name(), 1);
        else handle(event.getPlayer(), "drink", item.getType().name(), 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) { handle(event.getEnchanter(), "enchant", "", 1); }

    @EventHandler(ignoreCancelled = true)
    public void onDamageDealt(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        handle(player, "damage_deal", "", (long) event.getFinalDamage());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamageTaken(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event instanceof EntityDamageByEntityEvent) return;
        handle(player, "damage_take", "", (long) event.getFinalDamage());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getFrom().getWorld() != event.getTo().getWorld()) return;
        long dx = Math.round(event.getTo().getX() - event.getFrom().getX());
        long dy = Math.round(event.getTo().getY() - event.getFrom().getY());
        long dz = Math.round(event.getTo().getZ() - event.getFrom().getZ());
        long dist = (long) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist <= 0) return;
        if (event.getPlayer().isSprinting()) handle(event.getPlayer(), "sprint", "", dist);
        else handle(event.getPlayer(), "move", "", dist);
    }

    @EventHandler(ignoreCancelled = true)
    public void onJump(PlayerStatisticIncrementEvent event) {
        if (event.getStatistic() != org.bukkit.Statistic.JUMP) return;
        handle(event.getPlayer(), "jump", "", event.getNewValue() - event.getPreviousValue());
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerStatisticIncrementEvent event) {
        if (event.getStatistic() != org.bukkit.Statistic.SNEAK_TIME) return;
        handle(event.getPlayer(), "sneak", "", event.getNewValue() - event.getPreviousValue());
    }

    @EventHandler(ignoreCancelled = true)
    public void onTrade(InventoryClickEvent event) {
        if (event.getInventory().getType() != InventoryType.MERCHANT) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getSlot() != 2) return;
        handle(player, "trade", "", 1);
    }

    private void handle(Player player, String type, String extra, long amount) {
        // Если контракты отключены или сумма <= 0 — не обрабатываем прогресс
        if (!plugin.getConfig().getBoolean("contracts.enabled", true)) return;
        if (amount <= 0) return;
        
        PlayerProgress prog = progress.get(player.getUniqueId());
        if (prog == null) return;
        
        boolean changed = false;
        for (ContractDef def : contracts.values()) {
            if (prog.claimed.contains(def.id())) continue;
            if (!def.type().equals(type)) continue;
            if (!matchesExtra(def.extra(), extra)) continue;
            prog.addProgress(def.id(), amount);
            changed = true;
        }
        
        // Спам в чат о выполнении убран. Игрок сам увидит в /contract
    }

    private boolean matchesExtra(String required, String actual) {
        if (required == null || required.isEmpty() || required.equalsIgnoreCase("any")) return true;
        if (required.startsWith("#")) {
            if (actual == null) return false;
            Material mat = Material.matchMaterial(actual);
            if (mat == null) return false;
            return mat.isBlock() && org.bukkit.Tag.LOGS.isTagged(mat);
        }
        return required.equalsIgnoreCase(actual);
    }

    private List<String> pickDailyContracts() {
        List<ContractDef> pool = new ArrayList<>(contracts.values());
        Collections.shuffle(pool);
        List<String> result = new ArrayList<>();
        int count = Math.min(maxPerDay, pool.size());
        for (int i = 0; i < count; i++) result.add(pool.get(i).id());
        return result;
    }

    private void ensureDay(Player player) {
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Moscow")).toString();
        PlayerProgress prog = progress.computeIfAbsent(player.getUniqueId(), k -> new PlayerProgress());
        if (!today.equals(prog.day)) {
            prog.day = today;
            prog.dailyIds.clear();
            prog.progress.clear();
            prog.claimed.clear();
        }
    }

    private void loadPlayerData() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(playerDataFile);
        ConfigurationSection root = yaml.getConfigurationSection("players");
        if (root == null) return;
        for (String uuidStr : root.getKeys(false)) {
            try {
                UUID id = UUID.fromString(uuidStr);
                ConfigurationSection s = root.getConfigurationSection(uuidStr);
                if (s == null) continue;
                PlayerProgress prog = new PlayerProgress();
                prog.day = s.getString("day", "");
                prog.dailyIds = new ArrayList<>(s.getStringList("daily-ids"));
                prog.claimed.addAll(s.getStringList("claimed"));
                ConfigurationSection progressSection = s.getConfigurationSection("progress");
                if (progressSection != null) for (String key : progressSection.getKeys(false))
                    prog.progress.put(key, progressSection.getLong(key));
                progress.put(id, prog);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void savePlayerDataAsync() {
        plugin.getAsyncConfigSaver().updateYamlAsync(playerDataFile, yaml -> {
            yaml.set("players", null);
            for (Map.Entry<UUID, PlayerProgress> e : progress.entrySet()) {
                String base = "players." + e.getKey() + ".";
                PlayerProgress prog = e.getValue();
                yaml.set(base + "day", prog.day);
                yaml.set(base + "daily-ids", prog.dailyIds);
                yaml.set(base + "claimed", new ArrayList<>(prog.claimed));
                for (Map.Entry<String, Long> p : prog.progress.entrySet())
                    yaml.set(base + "progress." + p.getKey(), p.getValue());
            }
        });
    }

    private ItemStack filler() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) meta.itemName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    public record ContractDef(String id, String name, String type, String extra, long target,
                              Material icon, String category, int weight, List<Reward> rewards) {}

    public static final class Reward {
        private final String type;
        private final Map<?, ?> raw;
        public Reward(String type, Map<?, ?> raw) { this.type = type; this.raw = raw; }

        public void give(RytiniuPlugin plugin, Player player) {
            switch (type) {
                case "item" -> {
                    Material mat = Material.matchMaterial(String.valueOf(raw.get("material")));
                    if (mat == null) return;
                    int min = number(raw.get("amount-min"), 1);
                    int max = number(raw.get("amount-max"), min);
                    int chance = number(raw.get("chance"), 100);
                    if (ThreadLocalRandom.current().nextInt(100) >= chance) return;
                    int amount = min + ThreadLocalRandom.current().nextInt(Math.max(1, max - min + 1));
                    player.getInventory().addItem(new ItemStack(mat, amount)).values()
                            .forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
                }
                case "key" -> {
                    String box = String.valueOf(raw.get("box"));
                    String rarityStr = String.valueOf(raw.get("rarity"));
                    int amount = number(raw.get("amount"), 1);
                    ItemRarity rarity = ItemRarity.fromId(rarityStr);
                    for (int i = 0; i < amount; i++) plugin.getKeyManager().giveKey(player, box, rarity);
                }
                case "lootbox" -> {
                    String box = String.valueOf(raw.get("box"));
                    int amount = number(raw.get("amount"), 1);
                    for (int i = 0; i < amount; i++) plugin.getLootManager().giveLootBoxPublic(player, box);
                }
                case "coins" -> { }
                case "command" -> {
                    String cmd = String.valueOf(raw.get("command"));
                    if (cmd != null && !cmd.isBlank()) {
                        String parsed = cmd.replace("%player%", player.getName());
                        Bukkit.getGlobalRegionScheduler().run(plugin,
                                task -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed));
                    }
                }
                case "xp" -> player.giveExp(number(raw.get("amount"), 0));
                case "exp-levels" -> player.giveExpLevels(number(raw.get("amount"), 0));
            }
        }

        public String describe() {
            return switch (type) {
                case "item" -> {
                    String mat = String.valueOf(raw.get("material"));
                    String rus = MATERIAL_RU.getOrDefault(mat, mat);
                    int min = number(raw.get("amount-min"), 1);
                    int max = number(raw.get("amount-max"), min);
                    yield min == max ? rus + " ×" + min : rus + " ×" + min + "-" + max;
                }
                case "key" -> "Ключ «" + raw.get("box") + "» (" + raw.get("rarity") + ") ×" + number(raw.get("amount"), 1);
                case "lootbox" -> "Лутбокс «" + raw.get("box") + "» ×" + number(raw.get("amount"), 1);
                case "coins" -> "Монеты ×" + number(raw.get("amount"), 0);
                case "command" -> "Команда: " + raw.get("command");
                case "xp" -> "Опыт ×" + number(raw.get("amount"), 0);
                case "exp-levels" -> "Уровни ×" + number(raw.get("amount"), 0);
                default -> type;
            };
        }

        private static int number(Object value, int fallback) {
            if (value instanceof Number n) return n.intValue();
            try { return value == null ? fallback : Integer.parseInt(value.toString()); }
            catch (NumberFormatException e) { return fallback; }
        }
    }

    private static final class PlayerProgress {
        private String day = "";
        private List<String> dailyIds = new ArrayList<>();
        private final Map<String, Long> progress = new ConcurrentHashMap<>();
        private final java.util.Set<String> claimed = java.util.concurrent.ConcurrentHashMap.newKeySet();
        private long getProgress(String id) { return progress.getOrDefault(id, 0L); }
        private void addProgress(String id, long amount) { progress.merge(id, amount, Long::sum); }
    }

    private static final class ContractHolder implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, String> slots = new ConcurrentHashMap<>();
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }
}