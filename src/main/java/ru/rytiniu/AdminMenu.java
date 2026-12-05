package ru.rytiniu;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.event.player.PlayerTeleportEvent;

final class AdminMenu implements Listener {
    private static final String ADMIN_PERMISSION = RytiniuPlugin.ADMIN_PERMISSION;
    private static final String CRAFTS_PERMISSION = "rytiniu.crafts";

    // --- Ключи предметов ---
    public static final NamespacedKey INFINITE_WIND_CHARGE_KEY = new NamespacedKey("rytiniu", "infinite_wind_charge");
    public static final NamespacedKey WIND_BLADE_KEY = new NamespacedKey("rytiniu", "wind_blade");
    public static final NamespacedKey SKY_SHIELD_KEY = new NamespacedKey("rytiniu", "sky_shield");
    public static final NamespacedKey THUNDER_STAFF_KEY = new NamespacedKey("rytiniu", "thunder_staff");
    public static final NamespacedKey FIRE_TRAIL_KEY = new NamespacedKey("rytiniu", "fire_trail");
    public static final NamespacedKey WIND_STEP_KEY = new NamespacedKey("rytiniu", "wind_step");
    public static final NamespacedKey SPIDER_SENSE_KEY = new NamespacedKey("rytiniu", "spider_sense");
    public static final NamespacedKey VORTEX_MACE_KEY = new NamespacedKey("rytiniu", "vortex_mace");
    public static final NamespacedKey SHADOW_WEB_KEY = new NamespacedKey("rytiniu", "shadow_web");
    public static final NamespacedKey TIDE_STAFF_KEY = new NamespacedKey("rytiniu", "tide_staff");
    public static final NamespacedKey VORTEX_SCROLL_KEY = new NamespacedKey("rytiniu", "vortex_scroll");
    public static final NamespacedKey DARK_ORB_KEY = new NamespacedKey("rytiniu", "dark_orb");
    public static final NamespacedKey LIFE_SEED_KEY = new NamespacedKey("rytiniu", "life_seed");
    public static final NamespacedKey GRAVITY_MACE_KEY = new NamespacedKey("rytiniu", "gravity_mace");
    public static final NamespacedKey FATE_LINK_KEY = new NamespacedKey("rytiniu", "fate_link");
    public static final NamespacedKey FATE_LASSO_KEY = new NamespacedKey("rytiniu", "fate_lasso");
    public static final NamespacedKey WIND_BURST_KEY = new NamespacedKey("rytiniu", "wind_burst");
    public static final NamespacedKey BOTTLE_OF_WIND_KEY = new NamespacedKey("rytiniu", "bottle_of_wind");
    public static final NamespacedKey WIND_POWDER_KEY = new NamespacedKey("rytiniu", "wind_powder");
    public static final NamespacedKey FROST_ORB_KEY = new NamespacedKey("rytiniu", "frost_orb");
    public static final NamespacedKey LIFE_TOTEM_KEY = new NamespacedKey("rytiniu", "life_totem");
    public static final NamespacedKey HUNTER_EYE_KEY = new NamespacedKey("rytiniu", "hunter_eye");
    public static final NamespacedKey STAR_DASH_KEY = new NamespacedKey("rytiniu", "star_dash");
    public static final NamespacedKey DEVOURER_BLADE_KEY = new NamespacedKey("rytiniu", "devourer_blade");
    public static final NamespacedKey BERSERKER_HEART_KEY = new NamespacedKey("rytiniu", "berserker_heart");
    public static final NamespacedKey SINGULARITY_ORB_KEY = new NamespacedKey("rytiniu", "singularity_orb");
    public static final NamespacedKey RIFT_SIGIL_KEY = new NamespacedKey("rytiniu", "rift_sigil");
    public static final NamespacedKey PHOENIX_FEATHER_KEY = new NamespacedKey("rytiniu", "phoenix_feather");
    public static final NamespacedKey AURORA_TOTEM_KEY = new NamespacedKey("rytiniu", "aurora_totem");
    public static final NamespacedKey ITEM_RARITY_KEY = new NamespacedKey("rytiniu", "item_rarity");
    public static final NamespacedKey ITEM_ID_KEY = new NamespacedKey("rytiniu", "item_id");

    private static final List<Integer> CONTENT_SLOTS = List.of(
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    );
    private static final ItemStack FILLER = makeFiller();

    private final RytiniuPlugin plugin;
    private final CraftManager craftManager;
    private final CooldownManager cooldowns;
    private final FateLinkManager fateLinkManager;

    private final Inventory mainMenu;
    private final Inventory craftsMenu;
    private final Inventory enchItemsMenu;
    private final Inventory enchTogglesMenu;
    private final Inventory adminToolsMenu;
    private final List<MenuItem> itemEntries;

    AdminMenu(RytiniuPlugin plugin, CraftManager craftManager, CooldownManager cooldowns, FateLinkManager fateLinkManager) {
        this.plugin = plugin;
        this.craftManager = craftManager;
        this.cooldowns = cooldowns;
        this.fateLinkManager = fateLinkManager;

        itemEntries = createItemEntries();

        mainMenu = createInventory(MenuType.MAIN, 0, 45,
                Component.text("✦ Rytiniu ✦", NamedTextColor.DARK_AQUA));
        decorate(mainMenu);
        mainMenu.setItem(11, createItem(Material.WIND_CHARGE, "Кастомные предметы", NamedTextColor.AQUA,
                "Все уникальные предметы плагина", "Открыть"));
        mainMenu.setItem(13, createItem(Material.CRAFTING_TABLE, "Кастомные крафты", NamedTextColor.GREEN,
                "Включение/выключение рецептов", "Открыть"));
        mainMenu.setItem(15, createItem(Material.ENCHANTED_BOOK, "Зачарованные предметы", NamedTextColor.LIGHT_PURPLE,
                "Готовые предметы с зачарованиями", "Открыть"));
        mainMenu.setItem(19, createItem(Material.CHEST, "Лутбоксы и редкости", NamedTextColor.GOLD,
                "Открыть лутбоксы и смотреть счётчики", "Открыть"));
        mainMenu.setItem(21, createItem(Material.NETHERITE_CHESTPLATE, "Донат-наборы", NamedTextColor.LIGHT_PURPLE,
                "Открыть отдельное меню наборов", "Открыть"));
        mainMenu.setItem(23, createItem(Material.COMPARATOR, "Инструменты администратора", NamedTextColor.GOLD,
                "Здоровье, полёт, опыт и другие действия", "Открыть"));
        mainMenu.setItem(25, createItem(Material.ENCHANTING_TABLE, "Настройки зачарований", NamedTextColor.GOLD,
                "Переключатели пассивных эффектов", "Открыть"));
        mainMenu.setItem(27, createItem(Material.WRITABLE_BOOK, "Ошибки предметов", NamedTextColor.RED,
                "Просмотр сохранённых ошибок предметов", "/skyb errors"));
        mainMenu.setItem(29, createItem(Material.CLOCK, "Сбросить мои КД", NamedTextColor.YELLOW,
                "Сбрасывает все кулдауны", "Нажми"));
        mainMenu.setItem(33, createItem(Material.NETHER_STAR, "Активные связи", NamedTextColor.LIGHT_PURPLE,
                "Показать связи Нитью Судьбы", "Нажми"));
        mainMenu.setItem(31, createItem(Material.WITHER_SKELETON_SKULL, "Редактор боссов", NamedTextColor.DARK_PURPLE,
                "HP, броня, экипировка, спавн, лут", "Открыть"));
        mainMenu.setItem(35, createItem(Material.SPYGLASS, "Тест предметов", NamedTextColor.YELLOW,
                "Диагностика ПКМ и KД с КД-обходом для админа", "Переключить"));

        craftsMenu = createInventory(MenuType.CRAFTS, 0, 45,
                Component.text("✦ Rytiniu | Крафты ✦", NamedTextColor.GREEN));
        decorate(craftsMenu);
        craftsMenu.setItem(40, createBackButton());
        refreshCrafts();

        enchItemsMenu = createInventory(MenuType.ENCHANTED_ITEMS, 0, 45,
                Component.text("✦ Rytiniu | Зачарованные ✦", NamedTextColor.LIGHT_PURPLE));
        decorate(enchItemsMenu);
        enchItemsMenu.setItem(11, createWindStepBoots(true));
        enchItemsMenu.setItem(13, createSpiderHelmet(true));
        enchItemsMenu.setItem(15, createFireTrailBlade(true));
        enchItemsMenu.setItem(40, createBackButton());

        enchTogglesMenu = createInventory(MenuType.ENCHANT_TOGGLES, 0, 27,
                Component.text("✦ Rytiniu | Энчанты ✦", NamedTextColor.GOLD));
        decorate(enchTogglesMenu);
        enchTogglesMenu.setItem(22, createBackButton());
        refreshEnchToggles();

        adminToolsMenu = createInventory(MenuType.ADMIN_TOOLS, 0, 54,
                Component.text("✦ Инструменты администратора ✦", NamedTextColor.GOLD));
        decorate(adminToolsMenu);
        adminToolsMenu.setItem(11, createItem(Material.GOLDEN_APPLE, "Восстановить здоровье", NamedTextColor.RED,
                "Полностью восстановить здоровье", "Нажми"));
        adminToolsMenu.setItem(13, createItem(Material.COOKED_BEEF, "Восстановить сытость", NamedTextColor.GOLD,
                "Заполнить голод и насыщение", "Нажми"));
        adminToolsMenu.setItem(15, createItem(Material.MILK_BUCKET, "Снять эффекты", NamedTextColor.WHITE,
                "Удалить все активные эффекты зелий", "Нажми"));
        adminToolsMenu.setItem(19, createItem(Material.ANVIL, "Починить предмет", NamedTextColor.AQUA,
                "Починить предмет в основной руке", "Нажми"));
        adminToolsMenu.setItem(21, createItem(Material.FEATHER, "Переключить полёт", NamedTextColor.AQUA,
                "Включить или выключить полёт", "Нажми"));
        adminToolsMenu.setItem(23, createItem(Material.GRASS_BLOCK, "Режим игры", NamedTextColor.GREEN,
                "Переключить Выживание и Творческий режим", "Нажми"));
        adminToolsMenu.setItem(25, createItem(Material.EXPERIENCE_BOTTLE, "Добавить 10 уровней", NamedTextColor.GREEN,
                "Получить 10 уровней опыта", "Нажми"));
        adminToolsMenu.setItem(29, createItem(Material.ENDER_CHEST, "Эндер-сундук", NamedTextColor.DARK_PURPLE,
                "Открыть свой эндер-сундук", "Открыть"));
        adminToolsMenu.setItem(31, createItem(Material.CRAFTING_TABLE, "Верстак", NamedTextColor.YELLOW,
                "Открыть верстак", "Открыть"));
        adminToolsMenu.setItem(33, createItem(Material.RED_BED, "Точка возрождения", NamedTextColor.LIGHT_PURPLE,
                "Установить возрождение в текущем месте", "Нажми"));
        adminToolsMenu.setItem(37, createItem(Material.COMPASS, "К мировому спавну", NamedTextColor.AQUA,
                "Телепортироваться к точке появления мира", "Нажми"));
        adminToolsMenu.setItem(38, createItem(Material.CLOCK, "Установить день", NamedTextColor.YELLOW,
                "Установить время мира на утро", "Нажми"));
        adminToolsMenu.setItem(39, createItem(Material.BUCKET, "Очистить погоду", NamedTextColor.BLUE,
                "Отключить дождь и грозу на 10 минут", "Нажми"));
        adminToolsMenu.setItem(41, createItem(Material.IRON_CHESTPLATE, "Починить броню", NamedTextColor.AQUA,
                "Починить надетую броню", "Нажми"));
        adminToolsMenu.setItem(42, createItem(Material.GLOWSTONE_DUST, "Ночное зрение", NamedTextColor.LIGHT_PURPLE,
                "Включить или выключить ночное зрение", "Нажми"));
        adminToolsMenu.setItem(49, createBackButton());
    }

    public void openMain(Player p) { p.openInventory(mainMenu); }
    public void openItems(Player p) { openItemPage(p, 0); }
    public void openCrafts(Player p) { refreshCrafts(); p.openInventory(craftsMenu); }
    public void openEnchItems(Player p) { p.openInventory(enchItemsMenu); }
    public void openEnchToggles(Player p) { refreshEnchToggles(); p.openInventory(enchTogglesMenu); }

    private Inventory createInventory(MenuType type, int page, int size, Component title) {
        return new MenuHolder(type, page, size, title).getInventory();
    }

    private static int backSlot(MenuType type) {
        return switch (type) {
            case CRAFTS, ENCHANTED_ITEMS -> 40;
            case ADMIN_TOOLS -> 49;
            case ENCHANT_TOGGLES -> 22;
            default -> -1;
        };
    }

    private void refreshCrafts() {
        craftsMenu.setItem(10, toggleCraft("wind_blade", "Клинок Вихря", Material.DIAMOND_SWORD));
        craftsMenu.setItem(11, toggleCraft("sky_shield", "Щит Небес", Material.SHIELD));
        craftsMenu.setItem(12, toggleCraft("thunder_staff", "Посох Грома", Material.STICK));
        craftsMenu.setItem(13, toggleCraft("fire_trail_blade", "Клинок Огненного Следа", Material.GOLDEN_SWORD));
        craftsMenu.setItem(14, toggleCraft("vortex_mace", "Вихревой Молот", Material.MACE));
        craftsMenu.setItem(15, toggleCraft("shadow_web", "Паутина Теней", Material.COBWEB));
        craftsMenu.setItem(16, toggleCraft("tide_staff", "Посох Прилива", Material.PRISMARINE_SHARD));
        craftsMenu.setItem(19, toggleCraft("vortex_scroll", "Свиток Вихря", Material.PAPER));
        craftsMenu.setItem(20, toggleCraft("dark_orb", "Сфера Тьмы", Material.ENDER_EYE));
        craftsMenu.setItem(21, toggleCraft("life_seed", "Семя Жизни", Material.WHEAT_SEEDS));
        craftsMenu.setItem(22, toggleCraft("fate_link", "Нить Судьбы", Material.LEAD));
        craftsMenu.setItem(23, toggleCraft("wind_burst", "Порыв Ветра", Material.BREEZE_ROD));
        craftsMenu.setItem(24, toggleCraft("bottle_of_wind", "Бутылёк Ветра", Material.POTION));
        craftsMenu.setItem(25, toggleCraft("wind_powder", "Порох Ветра", Material.BLAZE_POWDER));
        craftsMenu.setItem(28, toggleCraft("frost_orb", "Ледяная сфера", Material.SNOWBALL));
        craftsMenu.setItem(29, toggleCraft("life_totem", "Тотем жизни", Material.TOTEM_OF_UNDYING));
        craftsMenu.setItem(30, toggleCraft("hunter_eye", "Светяшка", Material.GLOWSTONE_DUST));
        craftsMenu.setItem(31, toggleCraft("devourer_blade", "Клинок Пожирателя", Material.NETHERITE_SWORD));
        craftsMenu.setItem(32, toggleCraft("berserker_heart", "Сердце Берсерка", Material.HEART_OF_THE_SEA));
        craftsMenu.setItem(33, toggleCraft("singularity_orb", "Сфера Сингулярности", Material.ECHO_SHARD));
        craftsMenu.setItem(34, toggleCraft("rift_sigil", "Печать Разлома", Material.AMETHYST_SHARD));
        craftsMenu.setItem(38, toggleCraft("fate_lasso", "Лассо связи", Material.LEAD));
        craftsMenu.setItem(37, toggleCraft("star_dash", "Звёздный рывок", Material.ECHO_SHARD));
    }

    private void refreshEnchToggles() {
        enchTogglesMenu.setItem(10, toggleEnch("fire_trail", "Огненный след", Material.FIRE_CHARGE));
        enchTogglesMenu.setItem(12, toggleEnch("wind_step", "Ветряной шаг", Material.FEATHER));
        enchTogglesMenu.setItem(14, toggleEnch("spider_sense", "Паучье Чутьё", Material.SPIDER_EYE));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) return;

        if (slot == backSlot(holder.type)) {
            openMain(player);
            return;
        }

        switch (holder.type) {
            case MAIN -> handleMainClick(player, slot);
            case ITEMS -> handleItemClick(player, holder.page, slot);
            case CRAFTS -> handleCraftClick(player, slot);
            case ENCHANTED_ITEMS -> handleEnchantedItemClick(player, slot);
            case ENCHANT_TOGGLES -> handleEnchantmentToggleClick(player, slot);
            case ADMIN_TOOLS -> handleAdminToolClick(player, slot);
        }
    }

    private void handleMainClick(Player player, int slot) {
        if (!requirePermission(player, ADMIN_PERMISSION, true, "§cНедостаточно прав.")) return;
        switch (slot) {
            case 11 -> openItems(player);
            case 13 -> openCrafts(player);
            case 15 -> openEnchItems(player);
            case 19 -> plugin.openLootMenu(player);
            case 21 -> plugin.getDonorKitMenu().open(player);
            case 23 -> player.openInventory(adminToolsMenu);
            case 25 -> openEnchToggles(player);
            case 27 -> plugin.getErrorLogManager().open(player);
            case 31 -> plugin.getBossManager().open(player);
            case 35 -> {
                plugin.getItemStatistics().toggleTestMode(player);
                openMain(player);
            }
            case 29 -> {
                cooldowns.clear(player);
                player.sendMessage("§aТвои КД сброшены.");
                player.closeInventory();
            }
            case 33 -> showActiveLinks(player);
        }
    }

    private void handleAdminToolClick(Player player, int slot) {
        if (!requirePermission(player, ADMIN_PERMISSION, true, "§cНедостаточно прав.")) return;
        switch (slot) {
            case 11 -> {
                AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
                if (maxHealth != null) player.setHealth(maxHealth.getValue());
                player.sendMessage("§aЗдоровье восстановлено.");
            }
            case 13 -> {
                player.setFoodLevel(20);
                player.setSaturation(20.0f);
                player.setExhaustion(0.0f);
                player.sendMessage("§aГолод и насыщение восстановлены.");
            }
            case 15 -> {
                player.clearActivePotionEffects();
                player.sendMessage("§aЭффекты зелий сняты.");
            }
            case 19 -> repairHeldItem(player);
            case 21 -> {
                boolean canFly = !player.getAllowFlight();
                player.setAllowFlight(canFly);
                if (!canFly && player.isFlying()) player.setFlying(false);
                player.sendMessage(canFly ? "§aПолёт включён." : "§eПолёт выключен.");
            }
            case 23 -> {
                GameMode gameMode = player.getGameMode() == GameMode.CREATIVE
                        ? GameMode.SURVIVAL : GameMode.CREATIVE;
                player.setGameMode(gameMode);
                player.sendMessage("§aРежим игры: " + gameMode.name());
            }
            case 25 -> {
                player.giveExpLevels(10);
                player.sendMessage("§aДобавлено 10 уровней опыта.");
            }
            case 29 -> player.openInventory(player.getEnderChest());
            case 31 -> player.openWorkbench(null, true);
            case 33 -> {
                player.setBedSpawnLocation(player.getLocation(), true);
                player.sendMessage("§aТочка возрождения установлена.");
            }
            case 37 -> teleportToWorldSpawn(player);
            case 38 -> setWorldTime(player, 1000L);
            case 39 -> clearWorldWeather(player);
            case 41 -> repairArmor(player);
            case 42 -> toggleNightVision(player);
        }
    }

    private void repairHeldItem(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir() || !(item.getItemMeta() instanceof Damageable damageable)
                || damageable.getDamage() == 0) {
            player.sendMessage("§cВ основной руке нет повреждённого предмета.");
            return;
        }
        damageable.setDamage(0);
        item.setItemMeta(damageable);
        player.sendMessage("§aПредмет починен.");
    }

    private void teleportToWorldSpawn(Player player) {
        Location spawn = player.getWorld().getSpawnLocation();
        player.teleportAsync(spawn, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success ->
                player.getScheduler().run(plugin, task -> {
                    if (success) player.sendMessage("§aТелепортировано к мировому спавну.");
                    else player.sendMessage("§cНе удалось телепортироваться к мировому спавну.");
                }, null));
    }

    private void setWorldTime(Player player, long time) {
        var world = player.getWorld();
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> world.setTime(time));
        player.sendMessage("§aВремя мира установлено на день.");
    }

    private void clearWorldWeather(Player player) {
        var world = player.getWorld();
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            world.setStorm(false);
            world.setThundering(false);
            world.setClearWeatherDuration(20 * 60 * 10);
        });
        player.sendMessage("§aДождь и гроза отключены на 10 минут.");
    }

    private void repairArmor(Player player) {
        int repaired = 0;
        ItemStack[] armor = player.getInventory().getArmorContents();
        for (ItemStack item : armor) {
            if (item == null || item.getType().isAir()
                    || !(item.getItemMeta() instanceof Damageable damageable)
                    || damageable.getDamage() == 0) continue;
            damageable.setDamage(0);
            item.setItemMeta(damageable);
            repaired++;
        }
        player.getInventory().setArmorContents(armor);
        player.sendMessage(repaired == 0
                ? "§eПовреждённой брони нет."
                : "§aПочинено предметов брони: " + repaired + ".");
    }

    private void toggleNightVision(Player player) {
        if (player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
            player.sendMessage("§eНочное зрение выключено.");
        } else {
            player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 60 * 60 * 12,
                    0, false, false, true));
            player.sendMessage("§aНочное зрение включено на 12 часов.");
        }
    }

    private void handleItemClick(Player player, int page, int slot) {
        if (!requirePermission(player, ADMIN_PERMISSION, true, "§cНедостаточно прав.")) return;
        if (slot == 49) {
            openMain(player);
        } else if (slot == 48 && page + 1 < itemPageCount()) {
            openItemPage(player, page + 1);
        } else if (slot == 47 && page > 0) {
            openItemPage(player, page - 1);
        } else {
            int contentIndex = CONTENT_SLOTS.indexOf(slot);
            int entryIndex = page * CONTENT_SLOTS.size() + contentIndex;
            if (contentIndex >= 0 && entryIndex < itemEntries.size()) {
                giveItem(player, itemEntries.get(entryIndex).grantedItem.get());
            }
        }
    }

    private void handleEnchantedItemClick(Player player, int slot) {
        if (!requirePermission(player, ADMIN_PERMISSION, true, "§cНедостаточно прав.")) return;
        switch (slot) {
            case 11 -> giveItem(player, createWindStepBoots(false));
            case 13 -> giveItem(player, createSpiderHelmet(false));
            case 15 -> giveItem(player, createFireTrailBlade(false));
        }
    }

    private void handleCraftClick(Player player, int slot) {
        if (!player.hasPermission(CRAFTS_PERMISSION) && !player.hasPermission(ADMIN_PERMISSION)) {
            player.sendMessage("§cНедостаточно прав на изменение крафтов.");
            return;
        }
        String id = switch (slot) {
            case 10 -> "wind_blade";
            case 11 -> "sky_shield";
            case 12 -> "thunder_staff";
            case 13 -> "fire_trail_blade";
            case 14 -> "vortex_mace";
            case 15 -> "shadow_web";
            case 16 -> "tide_staff";
            case 19 -> "vortex_scroll";
            case 20 -> "dark_orb";
            case 21 -> "life_seed";
            case 22 -> "fate_link";
            case 23 -> "wind_burst";
            case 24 -> "bottle_of_wind";
            case 25 -> "wind_powder";
            case 28 -> "frost_orb";
            case 29 -> "life_totem";
            case 30 -> "hunter_eye";
            case 31 -> "devourer_blade";
            case 32 -> "berserker_heart";
            case 33 -> "singularity_orb";
            case 34 -> "rift_sigil";
            case 38 -> "fate_lasso";
            case 37 -> "star_dash";
            default -> null;
        };
        if (id == null) return;
        boolean enabled = !craftManager.isEnabled(id);
        craftManager.setEnabled(id, enabled);
        player.sendMessage("§aКрафт " + id + " теперь " + (enabled ? "§aвключен" : "§cвыключен") + "§a.");
        refreshCrafts();
    }

    private void handleEnchantmentToggleClick(Player player, int slot) {
        if (!requirePermission(player, ADMIN_PERMISSION, true, "§cНедостаточно прав.")) return;
        String id = switch (slot) {
            case 10 -> "fire_trail";
            case 12 -> "wind_step";
            case 14 -> "spider_sense";
            default -> null;
        };
        if (id == null) return;
        boolean enabled = !plugin.getConfig().getBoolean("enchantments." + id, true);
        plugin.getConfig().set("enchantments." + id, enabled);
        plugin.saveConfig();
        String name = switch (id) {
            case "fire_trail" -> "Огненный след";
            case "wind_step" -> "Ветряной шаг";
            case "spider_sense" -> "Паучье Чутьё";
            default -> id;
        };
        player.sendMessage("§aЗачарование " + name + " теперь " + (enabled ? "§aвключено" : "§cвыключено") + "§a.");
        refreshEnchToggles();
    }

    private void showActiveLinks(Player player) {
        var links = fateLinkManager.activeLinks();
        if (links.isEmpty()) {
            player.sendMessage("§7Активных связей нет.");
            return;
        }
        player.sendMessage("§dАктивные связи (" + links.size() + "):");
        for (FateLink link : links) {
            long seconds = Math.max(0, (link.expiresAt - System.currentTimeMillis()) / 1000);
            player.sendMessage("§7- §f" + fateLinkManager.playerName(link.a) + " §7↔ §f"
                    + fateLinkManager.playerName(link.b) + " §7(" + seconds + "с)");
        }
        player.closeInventory();
    }

    private boolean requirePermission(Player player, String permission, boolean closeOnFailure, String message) {
        if (player.hasPermission(permission)) return true;
        player.sendMessage(message);
        if (closeOnFailure) player.closeInventory();
        return false;
    }

    private void openItemPage(Player player, int page) {
        MenuHolder holder = new MenuHolder(MenuType.ITEMS, page, 54,
                Component.text("✦ Предметы " + (page + 1) + "/" + itemPageCount() + " ✦", NamedTextColor.AQUA));
        Inventory inventory = holder.getInventory();
        decorate(inventory);
        int start = page * CONTENT_SLOTS.size();
        int end = Math.min(start + CONTENT_SLOTS.size(), itemEntries.size());
        for (int i = start; i < end; i++) {
            inventory.setItem(CONTENT_SLOTS.get(i - start), itemEntries.get(i).menuItem.get());
        }
        inventory.setItem(49, createBackButton());
        if (page > 0) inventory.setItem(47, createPageButton("← Предыдущая"));
        if (page + 1 < itemPageCount()) inventory.setItem(48, createPageButton("Следующая →"));
        player.openInventory(inventory);
    }

    private int itemPageCount() {
        return (itemEntries.size() + CONTENT_SLOTS.size() - 1) / CONTENT_SLOTS.size();
    }

    private List<MenuItem> createItemEntries() {
        return List.of(
                    new MenuItem(() -> createWindCharge(true), () -> createWindCharge(false)),
                    new MenuItem(() -> createBoots(true), () -> createBoots(false)),
                    new MenuItem(() -> createWindBlade(true), () -> createWindBlade(false)),
                    new MenuItem(() -> createThunderStaff(true), () -> createThunderStaff(false)),
                    new MenuItem(() -> createSpear(true), () -> createSpear(false)),
                    new MenuItem(() -> createSkyShield(true), () -> createSkyShield(false)),
                    new MenuItem(() -> createVortexMace(true), () -> createVortexMace(false)),
                    new MenuItem(() -> createShadowWeb(true), () -> createShadowWeb(false)),
                    new MenuItem(() -> createTideStaff(true), () -> createTideStaff(false)),
                    new MenuItem(() -> createVortexScroll(true), () -> createVortexScroll(false)),
                    new MenuItem(() -> createDarkOrb(true), () -> createDarkOrb(false)),
                    new MenuItem(() -> createLifeSeed(true), () -> createLifeSeed(false)),
                    new MenuItem(() -> createGravityMace(true), () -> createGravityMace(false)),
                    new MenuItem(() -> createFateLink(true), () -> createFateLink(false)),
                    new MenuItem(() -> createWindBurst(true), () -> createWindBurst(false)),
                    new MenuItem(() -> createBottleOfWind(true), () -> createBottleOfWind(false)),
                    new MenuItem(() -> createWindPowder(true), () -> createWindPowder(false)),
                    new MenuItem(() -> createFrostOrb(true), () -> createFrostOrb(false)),
                    new MenuItem(() -> createLifeTotem(true), () -> createLifeTotem(false)),
                    new MenuItem(() -> createHunterEye(true), () -> createHunterEye(false)),
                    new MenuItem(() -> createDevourerBlade(true), () -> createDevourerBlade(false)),
                    new MenuItem(() -> createBerserkerHeart(true), () -> createBerserkerHeart(false)),
                    new MenuItem(() -> createSingularityOrb(true), () -> createSingularityOrb(false)),
                    new MenuItem(() -> createRiftSigil(true), () -> createRiftSigil(false)),
                    new MenuItem(() -> createPhoenixFeather(true), () -> createPhoenixFeather(false)),
                    new MenuItem(() -> createAuroraTotem(true), () -> createAuroraTotem(false)),
                    new MenuItem(() -> createFateLasso(true), () -> createFateLasso(false)),
                    new MenuItem(() -> createStarDash(true), () -> createStarDash(false)),
                    new MenuItem(() -> UtilityItems.createPortableCrafter(true), () -> UtilityItems.createPortableCrafter(false)),
                    new MenuItem(() -> UtilityItems.createSmithingChart(true), () -> UtilityItems.createSmithingChart(false)),
                    new MenuItem(() -> UtilityItems.createGardenSickle(true), () -> UtilityItems.createGardenSickle(false)),
                    new MenuItem(() -> UtilityItems.createMinerScanner(true), () -> UtilityItems.createMinerScanner(false)),
                    new MenuItem(() -> UtilityItems.createExperienceCrystal(true), () -> UtilityItems.createExperienceCrystal(false)),
                    new MenuItem(() -> UtilityItems.createWeatherVane(true), () -> UtilityItems.createWeatherVane(false)),
                    new MenuItem(() -> UtilityItems.createBrewingKit(true), () -> UtilityItems.createBrewingKit(false)),
                    new MenuItem(() -> UtilityItems.createCampMarker(true), () -> UtilityItems.createCampMarker(false)),
                    new MenuItem(() -> UtilityItems.createNaturalistGuide(true), () -> UtilityItems.createNaturalistGuide(false)),
                    new MenuItem(() -> UtilityItems.createFishingBait(true), () -> UtilityItems.createFishingBait(false)),
                    new MenuItem(() -> HornListener.createHorn("alarm", "Рог тревоги", NamedTextColor.RED, true),
                            () -> HornListener.createHorn("alarm", "Рог тревоги", NamedTextColor.RED, false)),
                    new MenuItem(() -> HornListener.createHorn("gather", "Рог сбора", NamedTextColor.GOLD, true),
                            () -> HornListener.createHorn("gather", "Рог сбора", NamedTextColor.GOLD, false)),
                    new MenuItem(() -> HornListener.createHorn("journey", "Рог странника", NamedTextColor.AQUA, true),
                            () -> HornListener.createHorn("journey", "Рог странника", NamedTextColor.AQUA, false))
        );
    }

    private static ItemStack makeFiller() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(" ").decoration(TextDecoration.ITALIC, false));
            item.setItemMeta(meta);
        }
        return item;
    }

    private static void decorate(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, FILLER.clone());
        ItemStack border = new ItemStack(Material.CYAN_STAINED_GLASS_PANE);
        ItemMeta borderMeta = border.getItemMeta();
        if (borderMeta != null) {
            borderMeta.itemName(Component.text(" ").decoration(TextDecoration.ITALIC, false));
            border.setItemMeta(borderMeta);
        }
        for (int slot = 0; slot < Math.min(9, inv.getSize()); slot++) inv.setItem(slot, border.clone());
        for (int slot : List.of(9, 17, 18, 26, 27, 35, 36, 44)) {
            if (slot < inv.getSize()) inv.setItem(slot, border.clone());
        }
    }

    private ItemStack toggleCraft(String id, String name, Material mat) {
        boolean on = craftManager.isEnabled(id);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name + (on ? " §a[ВКЛ]" : " §c[ВЫКЛ]"), NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Крафт", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text(on ? "Текущее: Включён" : "Текущее: Выключен", on ? NamedTextColor.GREEN : NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("Клик — переключить", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack toggleEnch(String id, String name, Material mat) {
        boolean on = plugin.getConfig().getBoolean("enchantments." + id, true);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name + (on ? " §a[ВКЛ]" : " §c[ВЫКЛ]"), NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Зачарование", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text(on ? "Текущее: Включено" : "Текущее: Выключено", on ? NamedTextColor.GREEN : NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("Клик — переключить", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createBackButton() {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text("← Назад", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text("В главное меню", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createPageButton(String name) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(name, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createItem(Material mat, String name, NamedTextColor color, String desc, String action) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text(desc, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("▶ " + action, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createWindCharge(boolean forMenu) {
        return createCustomItem(Material.WIND_CHARGE, "Бесконечный заряд ветра", NamedTextColor.AQUA,
                "ПКМ — запускает снаряд ветра (не тратится)",
                Map.of(), INFINITE_WIND_CHARGE_KEY, forMenu, "wind_charge");
    }

    private ItemStack createBoots(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_BOOTS, "Небесные ботинки", NamedTextColor.AQUA,
                "Защита IV, падение IV, скорость души III",
                Map.of(Enchantment.PROTECTION, 4, Enchantment.FEATHER_FALLING, 4, Enchantment.DEPTH_STRIDER, 3,
                        Enchantment.SOUL_SPEED, 3, Enchantment.UNBREAKING, 3), null, forMenu, null);
    }

    public static ItemStack createWindBlade(boolean forMenu) {
        return createCustomItem(Material.DIAMOND_SWORD, "Клинок Вихря", NamedTextColor.AQUA,
                "Отбрасывает врагов, даёт Скорость II",
                Map.of(Enchantment.SHARPNESS, 3, Enchantment.UNBREAKING, 3), WIND_BLADE_KEY, forMenu, "wind_blade");
    }

    public static ItemStack createThunderStaff(boolean forMenu) {
        return createCustomItem(Material.STICK, "Посох Грома", NamedTextColor.YELLOW,
                "ПКМ — вызывает молнию в точке взгляда",
                Map.of(), THUNDER_STAFF_KEY, forMenu, "thunder_staff");
    }

    private ItemStack createSpear(boolean forMenu) {
        return createCustomItem(Material.TRIDENT, "Копьё грома", NamedTextColor.LIGHT_PURPLE,
                "Пронзание V, верность III, гром",
                Map.of(Enchantment.IMPALING, 5, Enchantment.LOYALTY, 3, Enchantment.CHANNELING, 1, Enchantment.UNBREAKING, 3), null, forMenu, null);
    }

    public static ItemStack createSkyShield(boolean forMenu) {
        return createCustomItem(Material.SHIELD, "Щит Небес", NamedTextColor.GOLD,
                "Иммунитет к падению, пока в левой руке",
                Map.of(Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1), SKY_SHIELD_KEY, forMenu, null);
    }

    public static ItemStack createVortexMace(boolean forMenu) {
        return createCustomItem(Material.MACE, "Вихревой Молот", NamedTextColor.DARK_AQUA,
                "При ударе с высоты 3+ блоков притягивает врагов в радиусе 5 блоков",
                Map.of(Enchantment.DENSITY, 3, Enchantment.UNBREAKING, 3), VORTEX_MACE_KEY, forMenu, null);
    }

    public static ItemStack createShadowWeb(boolean forMenu) {
        return createCustomItem(Material.COBWEB, "Паутина Теней", NamedTextColor.DARK_PURPLE,
                "ПКМ — замедляет врагов (Slowness IV) и слепит на 2 сек",
                Map.of(), SHADOW_WEB_KEY, forMenu, "shadow_web");
    }

    public static ItemStack createTideStaff(boolean forMenu) {
        return createCustomItem(Material.PRISMARINE_SHARD, "Посох Прилива", NamedTextColor.BLUE,
                "ПКМ — волна воды отбрасывает врагов и замедляет",
                Map.of(), TIDE_STAFF_KEY, forMenu, "tide_staff");
    }

    public static ItemStack createVortexScroll(boolean forMenu) {
        return createCustomItem(Material.PAPER, "Свиток Вихря", NamedTextColor.AQUA,
                "ПКМ — телепортирует на 10 блоков вперёд (одноразовый)",
                Map.of(), VORTEX_SCROLL_KEY, forMenu, "vortex_scroll");
    }

    public static ItemStack createDarkOrb(boolean forMenu) {
        return createCustomItem(Material.ENDER_EYE, "Сфера Тьмы", NamedTextColor.DARK_PURPLE,
                "ПКМ — гасит источники света в радиусе 10 блоков на 5 сек",
                Map.of(), DARK_ORB_KEY, forMenu, "dark_orb");
    }

    public static ItemStack createLifeSeed(boolean forMenu) {
        return createCustomItem(Material.WHEAT_SEEDS, "Семя Жизни", NamedTextColor.GREEN,
                "ПКМ по земле — мгновенно выращивает культуры (одноразовое)",
                Map.of(), LIFE_SEED_KEY, forMenu, "life_seed");
    }

    public static ItemStack createGravityMace(boolean forMenu) {
        return createCustomItem(Material.MACE, "Гравитационный Молот", NamedTextColor.DARK_AQUA,
                "Пассивка: ломает щиты. ПКМ: поле. ЛКМ: рывок. Shift+ПКМ: заряд; удар через 2–5 сек наносит 4–10 HP, сброс через 7 сек.",
                Map.of(Enchantment.DENSITY, 5, Enchantment.UNBREAKING, 5), GRAVITY_MACE_KEY, forMenu, null);
    }

    public static ItemStack createFateLink(boolean forMenu) {
        return createCustomItem(Material.LEAD, "Нить Судьбы", NamedTextColor.LIGHT_PURPLE,
                "ПКМ по игроку — связать на 60 сек (урон делится 50/50). Shift+ПКМ — разорвать (КД 5 мин).",
                Map.of(Enchantment.UNBREAKING, 3), FATE_LINK_KEY, forMenu, "fate_link");
    }

    public static ItemStack createFateLasso(boolean forMenu) {
        return createCustomItem(Material.LEAD, "Лассо связи", NamedTextColor.LIGHT_PURPLE,
                "ПКМ по игроку — привязать его и вести за собой. Связь разрывается дальше 25 блоков.",
                Map.of(Enchantment.UNBREAKING, 3), FATE_LASSO_KEY, forMenu, "fate_lasso");
    }

    public static ItemStack createWindBurst(boolean forMenu) {
        return createCustomItem(Material.BREEZE_ROD, "Порыв Ветра", NamedTextColor.AQUA,
                "ПКМ — мгновенно телепортирует на 15 блоков вверх",
                Map.of(Enchantment.UNBREAKING, 3), WIND_BURST_KEY, forMenu, "wind_burst");
    }

    public static ItemStack createBottleOfWind(boolean forMenu) {
        return createCustomItem(Material.HONEY_BOTTLE, "Бутылёк с Ветром", NamedTextColor.AQUA,
                "ПКМ — выпить и получить Скорость II и Прыжок II на 15 сек",
                Map.of(), BOTTLE_OF_WIND_KEY, forMenu, null);
    }

    public static ItemStack createWindPowder(boolean forMenu) {
        return createCustomItem(Material.BLAZE_POWDER, "Порох Ветра", NamedTextColor.YELLOW,
                "ПКМ в руке при предмете в другой руке — улучшает выбранное зачарование на 1 уровень",
                Map.of(), WIND_POWDER_KEY, forMenu, null);
    }

    public static ItemStack createFrostOrb(boolean forMenu) {
        return createCustomItem(Material.SNOWBALL, "Ледяная сфера", NamedTextColor.AQUA,
                "ПКМ — замедляет и ослабляет врагов в радиусе 6 блоков",
                Map.of(), FROST_ORB_KEY, forMenu, "frost_orb");
    }

    public static ItemStack createLifeTotem(boolean forMenu) {
        return createCustomItem(Material.TOTEM_OF_UNDYING, "Тотем жизни", NamedTextColor.GREEN,
                "ПКМ — восстанавливает 4 сердца и даёт Регенерацию II на 5 сек",
                Map.of(Enchantment.UNBREAKING, 3), LIFE_TOTEM_KEY, forMenu, "life_totem");
    }

    public static ItemStack createHunterEye(boolean forMenu) {
        return createCustomItem(Material.GLOWSTONE_DUST, "Светяшка", NamedTextColor.LIGHT_PURPLE,
                "ПКМ — подсвечивает живых существ в радиусе 12 блоков на 10 сек",
                Map.of(), HUNTER_EYE_KEY, forMenu, "hunter_eye");
    }

    public static ItemStack createStarDash(boolean forMenu) {
        return createCustomItem(Material.ECHO_SHARD, "Звёздный рывок", NamedTextColor.AQUA,
                "ПКМ — рывок на безопасное место до 8 блоков вперёд (КД 30 сек)",
                Map.of(Enchantment.UNBREAKING, 3), STAR_DASH_KEY, forMenu, "star_dash");
    }

    public static ItemStack createDevourerBlade(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_SWORD, "Клинок Пожирателя", NamedTextColor.DARK_RED,
                "Удар возвращает 1 сердце (КД 3 сек)",
                Map.of(Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3), DEVOURER_BLADE_KEY, forMenu, null);
    }

    public static ItemStack createBerserkerHeart(boolean forMenu) {
        return createCustomItem(Material.HEART_OF_THE_SEA, "Сердце Берсерка", NamedTextColor.RED,
                "ПКМ — Сила II и Скорость II на 8 сек, затем Слабость на 4 сек (КД 45 сек)",
                Map.of(), BERSERKER_HEART_KEY, forMenu, null);
    }

    public static ItemStack createSingularityOrb(boolean forMenu) {
        return createCustomItem(Material.ECHO_SHARD, "Сфера Сингулярности", NamedTextColor.DARK_PURPLE,
                "ПКМ — притягивает врагов к точке взгляда в радиусе 7 блоков (КД 20 сек)",
                Map.of(), SINGULARITY_ORB_KEY, forMenu, null);
    }

    public static ItemStack createRiftSigil(boolean forMenu) {
        return createCustomItem(Material.AMETHYST_SHARD, "Печать Разлома", NamedTextColor.LIGHT_PURPLE,
                "ПКМ по игроку — телепорт за спину (до 20 блоков, КД 30 сек)",
                Map.of(), RIFT_SIGIL_KEY, forMenu, null);
    }

    public static ItemStack createPhoenixFeather(boolean forMenu) {
        return createCustomItem(Material.FEATHER, "Перо Феникса", NamedTextColor.GOLD,
                "ПКМ — Огнестойкость II и мгновенное лечение 2 сердца",
                Map.of(Enchantment.UNBREAKING, 5), PHOENIX_FEATHER_KEY, forMenu, "phoenix_feather");
    }

    public static ItemStack createAuroraTotem(boolean forMenu) {
        return createCustomItem(Material.TOTEM_OF_UNDYING, "Тотем Авроры", NamedTextColor.AQUA,
                "ПКМ — снимает вредные эффекты и даёт Золотое сердце",
                Map.of(Enchantment.UNBREAKING, 5), AURORA_TOTEM_KEY, forMenu, "aurora_totem");
    }

    private ItemStack createWindStepBoots(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_BOOTS, "Ботинки Ветряного Шага", NamedTextColor.AQUA,
                "При уроне: Скорость II и Невидимость 3 сек",
                Map.of(Enchantment.PROTECTION, 3, Enchantment.FEATHER_FALLING, 3, Enchantment.UNBREAKING, 3),
                WIND_STEP_KEY, forMenu, null);
    }

    public static ItemStack createFireTrailBlade(boolean forMenu) {
        return createCustomItem(Material.GOLDEN_SWORD, "Клинок Огненного Следа", NamedTextColor.RED,
                "ПКМ — поджигает блок перед собой",
                Map.of(Enchantment.FIRE_ASPECT, 3, Enchantment.UNBREAKING, 3), FIRE_TRAIL_KEY, forMenu, null);
    }

    private ItemStack createSpiderHelmet(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_HELMET, "Шлем Паучьего Чутья", NamedTextColor.DARK_PURPLE,
                "При уроне: подсвечивает атакующего на 5 сек + Скорость I на 3 сек",
                Map.of(Enchantment.PROTECTION, 3, Enchantment.UNBREAKING, 3), SPIDER_SENSE_KEY, forMenu, null);
    }

    private static ItemStack createCustomItem(Material mat, String name, NamedTextColor color, String desc,
                                              Map<Enchantment, Integer> ench, NamespacedKey key,
                                              boolean forMenu, String cooldownId) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new java.util.ArrayList<>();
        lore.add(Component.text(desc, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        if (cooldownId != null) {
            lore.add(Component.empty());
            lore.add(Component.text("КД: управляется плагином", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        }
        if (forMenu) {
            lore.add(Component.empty());
            lore.add(Component.text("▶ Нажми, чтобы получить", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        ench.forEach((e, l) -> meta.addEnchant(e, l, true));
        if (key != null) meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        if (key != null) meta.getPersistentDataContainer().set(ITEM_ID_KEY, PersistentDataType.STRING, key.getKey());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private void giveItem(Player p, ItemStack item) {
        Map<Integer, ItemStack> overflow = p.getInventory().addItem(item);
        if (overflow.isEmpty()) {
            p.sendMessage("§aПредмет добавлен в инвентарь.");
        } else {
            overflow.values().forEach(overflowItem ->
                    p.getWorld().dropItemNaturally(p.getLocation(), overflowItem));
            p.sendMessage("§eПредмет выдан частично: свободного места не хватило.");
        }
    }

    private enum MenuType {
        MAIN,
        ITEMS,
        CRAFTS,
        ENCHANTED_ITEMS,
        ENCHANT_TOGGLES,
        ADMIN_TOOLS
    }

    private static final class MenuHolder implements InventoryHolder {
        private final MenuType type;
        private final int page;
        private final Inventory inventory;

        private MenuHolder(MenuType type, int page, int size, Component title) {
            this.type = type;
            this.page = page;
            this.inventory = Bukkit.createInventory(this, size, title);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private record MenuItem(Supplier<ItemStack> menuItem, Supplier<ItemStack> grantedItem) {}
}