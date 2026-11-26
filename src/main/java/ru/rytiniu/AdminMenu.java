package ru.rytiniu;

import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

final class AdminMenu implements Listener, InventoryHolder {
    private static final String ADMIN_PERMISSION = "rytiniu.admin";
    private static final String CRAFTS_PERMISSION = "rytiniu.crafts";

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

    private final RytiniuPlugin plugin;
    private final CraftManager craftManager;

    private final Inventory mainMenu;
    private final Inventory itemsMenu;
    private final Inventory craftsMenu;
    private final Inventory enchItemsMenu;
    private final Inventory enchTogglesMenu;

    AdminMenu(RytiniuPlugin plugin, CraftManager craftManager) {
        this.plugin = plugin;
        this.craftManager = craftManager;

        mainMenu = Bukkit.createInventory(this, 27, Component.text("Rytiniu | Панель"));
        mainMenu.setItem(10, createItem(Material.WIND_CHARGE, "Кастомные предметы", NamedTextColor.AQUA, "Открыть меню предметов"));
        mainMenu.setItem(12, createItem(Material.CRAFTING_TABLE, "Кастомные крафты", NamedTextColor.GREEN, "Открыть меню крафтов"));
        mainMenu.setItem(14, createItem(Material.ENCHANTED_BOOK, "Кастомные зачарования", NamedTextColor.LIGHT_PURPLE, "Открыть меню зачарованных предметов"));
        mainMenu.setItem(16, createItem(Material.COMPARATOR, "Настройки зачарований", NamedTextColor.GOLD, "Открыть меню переключателей зачарований"));

        itemsMenu = Bukkit.createInventory(this, 45, Component.text("Rytiniu | Предметы"));
        itemsMenu.setItem(10, createWindCharge(true));
        itemsMenu.setItem(11, createBoots(true));
        itemsMenu.setItem(12, createWindBlade(true));
        itemsMenu.setItem(13, createThunderStaff(true));
        itemsMenu.setItem(14, createSpear(true));
        itemsMenu.setItem(15, createSkyShield(true));
        itemsMenu.setItem(16, createVortexMace(true));
        itemsMenu.setItem(17, createShadowWeb(true));
        itemsMenu.setItem(18, createTideStaff(true));
        itemsMenu.setItem(19, createVortexScroll(true));
        itemsMenu.setItem(20, createDarkOrb(true));
        itemsMenu.setItem(21, createLifeSeed(true));
        itemsMenu.setItem(22, createGravityMace(true));
        itemsMenu.setItem(44, createBackButton());

        craftsMenu = Bukkit.createInventory(this, 27, Component.text("Rytiniu | Крафты"));
        craftsMenu.setItem(10, toggleCraft("wind_blade", "Клинок Вихря", Material.DIAMOND_SWORD));
        craftsMenu.setItem(11, toggleCraft("sky_shield", "Щит Небес", Material.SHIELD));
        craftsMenu.setItem(12, toggleCraft("thunder_staff", "Посох Грома", Material.STICK));
        craftsMenu.setItem(13, toggleCraft("fire_trail_blade", "Клинок Огненного Следа", Material.GOLDEN_SWORD));
        craftsMenu.setItem(14, toggleCraft("vortex_mace", "Вихревой Молот", Material.MACE));
        craftsMenu.setItem(15, toggleCraft("shadow_web", "Паутина Теней", Material.COBWEB));
        craftsMenu.setItem(16, toggleCraft("tide_staff", "Посох Прилива", Material.PRISMARINE_SHARD));
        craftsMenu.setItem(26, createBackButton());

        enchItemsMenu = Bukkit.createInventory(this, 36, Component.text("Rytiniu | Зачарованные предметы"));
        enchItemsMenu.setItem(10, createWindStepBoots(true));
        enchItemsMenu.setItem(11, createSpiderHelmet(true));
        enchItemsMenu.setItem(12, createFireTrailBlade(true));
        enchItemsMenu.setItem(35, createBackButton());

        enchTogglesMenu = Bukkit.createInventory(this, 27, Component.text("Rytiniu | Настройки зачарований"));
        enchTogglesMenu.setItem(10, toggleEnch("fire_trail", "Огненный след", Material.FIRE_CHARGE));
        enchTogglesMenu.setItem(11, toggleEnch("wind_step", "Ветряной шаг", Material.FEATHER));
        enchTogglesMenu.setItem(12, toggleEnch("spider_sense", "Паучье Чутьё", Material.SPIDER_EYE));
        enchTogglesMenu.setItem(26, createBackButton());
    }

    public void openMain(Player p) { p.openInventory(mainMenu); }
    public void openItems(Player p) { p.openInventory(itemsMenu); }
    public void openCrafts(Player p) { refreshCrafts(); p.openInventory(craftsMenu); }
    public void openEnchItems(Player p) { p.openInventory(enchItemsMenu); }
    public void openEnchToggles(Player p) { refreshEnchToggles(); p.openInventory(enchTogglesMenu); }

    private void refreshCrafts() {
        craftsMenu.setItem(10, toggleCraft("wind_blade", "Клинок Вихря", Material.DIAMOND_SWORD));
        craftsMenu.setItem(11, toggleCraft("sky_shield", "Щит Небес", Material.SHIELD));
        craftsMenu.setItem(12, toggleCraft("thunder_staff", "Посох Грома", Material.STICK));
        craftsMenu.setItem(13, toggleCraft("fire_trail_blade", "Клинок Огненного Следа", Material.GOLDEN_SWORD));
        craftsMenu.setItem(14, toggleCraft("vortex_mace", "Вихревой Молот", Material.MACE));
        craftsMenu.setItem(15, toggleCraft("shadow_web", "Паутина Теней", Material.COBWEB));
        craftsMenu.setItem(16, toggleCraft("tide_staff", "Посох Прилива", Material.PRISMARINE_SHARD));
    }

    private void refreshEnchToggles() {
        enchTogglesMenu.setItem(10, toggleEnch("fire_trail", "Огненный след", Material.FIRE_CHARGE));
        enchTogglesMenu.setItem(11, toggleEnch("wind_step", "Ветряной шаг", Material.FEATHER));
        enchTogglesMenu.setItem(12, toggleEnch("spider_sense", "Паучье Чутьё", Material.SPIDER_EYE));
    }

    @Override
    public @NotNull Inventory getInventory() { return mainMenu; }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() != this) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        boolean inMain = top.equals(mainMenu);
        boolean inItems = top.equals(itemsMenu);
        boolean inCrafts = top.equals(craftsMenu);
        boolean inEnchItems = top.equals(enchItemsMenu);
        boolean inEnchToggles = top.equals(enchTogglesMenu);

        if (slot == 44 && inItems) { openMain(player); return; }
        if (slot == 35 && inEnchItems) { openMain(player); return; }
        if (slot == 26 && (inCrafts || inEnchToggles)) { openMain(player); return; }

        if (inMain) {
            if (!player.hasPermission(ADMIN_PERMISSION)) { player.closeInventory(); player.sendMessage("§cНедостаточно прав."); return; }
            switch (slot) {
                case 10 -> openItems(player);
                case 12 -> openCrafts(player);
                case 14 -> openEnchItems(player);
                case 16 -> openEnchToggles(player);
            }
            return;
        }

        if (inItems) {
            if (!player.hasPermission(ADMIN_PERMISSION)) { player.closeInventory(); player.sendMessage("§cНедостаточно прав."); return; }
            switch (slot) {
                case 10 -> giveItem(player, createWindCharge(false));
                case 11 -> giveItem(player, createBoots(false));
                case 12 -> giveItem(player, createWindBlade(false));
                case 13 -> giveItem(player, createThunderStaff(false));
                case 14 -> giveItem(player, createSpear(false));
                case 15 -> giveItem(player, createSkyShield(false));
                case 16 -> giveItem(player, createVortexMace(false));
                case 17 -> giveItem(player, createShadowWeb(false));
                case 18 -> giveItem(player, createTideStaff(false));
                case 19 -> giveItem(player, createVortexScroll(false));
                case 20 -> giveItem(player, createDarkOrb(false));
                case 21 -> giveItem(player, createLifeSeed(false));
                case 22 -> giveItem(player, createGravityMace(false));
            }
            return;
        }

        if (inEnchItems) {
            if (!player.hasPermission(ADMIN_PERMISSION)) { player.closeInventory(); player.sendMessage("§cНедостаточно прав."); return; }
            switch (slot) {
                case 10 -> giveItem(player, createWindStepBoots(false));
                case 11 -> giveItem(player, createSpiderHelmet(false));
                case 12 -> giveItem(player, createFireTrailBlade(false));
            }
            return;
        }

        if (inCrafts) {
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
                default -> null;
            };
            if (id != null) {
                boolean newVal = !craftManager.isEnabled(id);
                craftManager.setEnabled(id, newVal);
                player.sendMessage("§aКрафт " + id + " теперь " + (newVal ? "§aвключен" : "§cвыключен") + "§a.");
                refreshCrafts();
            }
            return;
        }

        if (inEnchToggles) {
            if (!player.hasPermission(ADMIN_PERMISSION)) { player.sendMessage("§cНедостаточно прав."); return; }
            String id = switch (slot) {
                case 10 -> "fire_trail";
                case 11 -> "wind_step";
                case 12 -> "spider_sense";
                default -> null;
            };
            if (id != null) {
                boolean newVal = !plugin.getConfig().getBoolean("enchantments." + id, true);
                plugin.getConfig().set("enchantments." + id, newVal);
                plugin.saveConfig();
                String name = switch (id) {
                    case "fire_trail" -> "Огненный след";
                    case "wind_step" -> "Ветряной шаг";
                    case "spider_sense" -> "Паучье Чутьё";
                    default -> id;
                };
                player.sendMessage("§aЗачарование " + name + " теперь " + (newVal ? "§aвключено" : "§cвыключено") + "§a.");
                refreshEnchToggles();
            }
        }
    }

    private ItemStack toggleCraft(String id, String name, Material mat) {
        boolean on = craftManager.isEnabled(id);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name + (on ? " §a[ВКЛ]" : " §c[ВЫКЛ]"), NamedTextColor.WHITE));
        meta.lore(List.of(
                Component.text("Крафт", NamedTextColor.GRAY),
                Component.text(on ? "Текущее: Включён" : "Текущее: Выключен", on ? NamedTextColor.GREEN : NamedTextColor.RED)
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack toggleEnch(String id, String name, Material mat) {
        boolean on = plugin.getConfig().getBoolean("enchantments." + id, true);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name + (on ? " §a[ВКЛ]" : " §c[ВЫКЛ]"), NamedTextColor.WHITE));
        meta.lore(List.of(
                Component.text("Зачарование", NamedTextColor.GRAY),
                Component.text(on ? "Текущее: Включено" : "Текущее: Выключено", on ? NamedTextColor.GREEN : NamedTextColor.RED)
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createBackButton() {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text("Назад", NamedTextColor.YELLOW));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, String name, NamedTextColor color, String desc) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, color));
        meta.lore(List.of(Component.text(desc, NamedTextColor.GRAY)));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createWindCharge(boolean forMenu) {
        ItemStack item = new ItemStack(Material.WIND_CHARGE);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text("Бесконечный заряд ветра", NamedTextColor.AQUA));
        meta.lore(forMenu
                ? List.of(Component.text("ПКМ — запускает снаряд ветра (не тратится)", NamedTextColor.GRAY),
                          Component.text("Нажмите, чтобы получить", NamedTextColor.YELLOW))
                : List.of(Component.text("ПКМ — запускает снаряд ветра (не тратится)", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(INFINITE_WIND_CHARGE_KEY, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createBoots(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_BOOTS, "Небесные ботинки", NamedTextColor.AQUA,
                "Защита IV, падение IV, скорость души III",
                Map.of(Enchantment.PROTECTION, 4, Enchantment.FEATHER_FALLING, 4, Enchantment.DEPTH_STRIDER, 3,
                        Enchantment.SOUL_SPEED, 3, Enchantment.UNBREAKING, 3), null, forMenu);
    }

    public static ItemStack createWindBlade(boolean forMenu) {
        return createCustomItem(Material.DIAMOND_SWORD, "Клинок Вихря", NamedTextColor.AQUA,
                "Отбрасывает врагов, даёт Скорость II (КД 15 сек)",
                Map.of(Enchantment.SHARPNESS, 3, Enchantment.UNBREAKING, 3), WIND_BLADE_KEY, forMenu);
    }

    public static ItemStack createThunderStaff(boolean forMenu) {
        return createCustomItem(Material.STICK, "Посох Грома", NamedTextColor.YELLOW,
                "ПКМ — вызывает молнию (5 сек кулдаун)", Map.of(), THUNDER_STAFF_KEY, forMenu);
    }

    private ItemStack createSpear(boolean forMenu) {
        return createCustomItem(Material.TRIDENT, "Копьё грома", NamedTextColor.LIGHT_PURPLE,
                "Пронзание V, верность III, гром",
                Map.of(Enchantment.IMPALING, 5, Enchantment.LOYALTY, 3, Enchantment.CHANNELING, 1, Enchantment.UNBREAKING, 3), null, forMenu);
    }

    public static ItemStack createSkyShield(boolean forMenu) {
        return createCustomItem(Material.SHIELD, "Щит Небес", NamedTextColor.GOLD,
                "Иммунитет к падению, пока в левой руке",
                Map.of(Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1), SKY_SHIELD_KEY, forMenu);
    }

    public static ItemStack createVortexMace(boolean forMenu) {
        return createCustomItem(Material.MACE, "Вихревой Молот", NamedTextColor.DARK_AQUA,
                "При ударе с высоты 3+ блоков притягивает врагов в радиусе 5 блоков",
                Map.of(Enchantment.DENSITY, 3, Enchantment.UNBREAKING, 3), VORTEX_MACE_KEY, forMenu);
    }

    public static ItemStack createShadowWeb(boolean forMenu) {
        return createCustomItem(Material.COBWEB, "Паутина Теней", NamedTextColor.DARK_PURPLE,
                "ПКМ — замедляет врагов (Slowness IV) и слепит на 1 сек (КД 10 сек)",
                Map.of(), SHADOW_WEB_KEY, forMenu);
    }

    public static ItemStack createTideStaff(boolean forMenu) {
        return createCustomItem(Material.PRISMARINE_SHARD, "Посох Прилива", NamedTextColor.BLUE,
                "ПКМ — волна воды отбрасывает врагов и замедляет (КД 8 сек)",
                Map.of(), TIDE_STAFF_KEY, forMenu);
    }

    public static ItemStack createVortexScroll(boolean forMenu) {
        return createCustomItem(Material.PAPER, "Свиток Вихря", NamedTextColor.AQUA,
                "ПКМ — телепортирует на 10 блоков вперёд (КД 10 сек, одноразовый)",
                Map.of(), VORTEX_SCROLL_KEY, forMenu);
    }

    public static ItemStack createDarkOrb(boolean forMenu) {
        return createCustomItem(Material.ENDER_EYE, "Сфера Тьмы", NamedTextColor.DARK_PURPLE,
                "ПКМ — гасит источники света в радиусе 10 блоков на 5 сек (КД 30 сек)",
                Map.of(), DARK_ORB_KEY, forMenu);
    }

    public static ItemStack createLifeSeed(boolean forMenu) {
        return createCustomItem(Material.WHEAT_SEEDS, "Семя Жизни", NamedTextColor.GREEN,
                "ПКМ по земле — мгновенно выращивает дуб (КД 5 сек, одноразовое)",
                Map.of(), LIFE_SEED_KEY, forMenu);
    }

    public static ItemStack createGravityMace(boolean forMenu) {
        return createCustomItem(Material.MACE, "Гравитационный Молот", NamedTextColor.DARK_AQUA,
                "Пассивка: ломает щиты. ПКМ: поле. ЛКМ: рывок. Shift+ПКМ: ульта.",
                Map.of(Enchantment.DENSITY, 5, Enchantment.UNBREAKING, 5), GRAVITY_MACE_KEY, forMenu);
    }

    private ItemStack createWindStepBoots(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_BOOTS, "Ботинки Ветряного Шага", NamedTextColor.AQUA,
                "При уроне: Скорость II и Невидимость 3 сек",
                Map.of(Enchantment.PROTECTION, 3, Enchantment.FEATHER_FALLING, 3, Enchantment.UNBREAKING, 3),
                WIND_STEP_KEY, forMenu);
    }

    public static ItemStack createFireTrailBlade(boolean forMenu) {
        return createCustomItem(Material.GOLDEN_SWORD, "Клинок Огненного Следа", NamedTextColor.RED,
                "ПКМ — поджигает блок перед собой (тратит 1 прочность)",
                Map.of(Enchantment.FIRE_ASPECT, 3, Enchantment.UNBREAKING, 3), FIRE_TRAIL_KEY, forMenu);
    }

    private ItemStack createSpiderHelmet(boolean forMenu) {
        return createCustomItem(Material.NETHERITE_HELMET, "Шлем Паучьего Чутья", NamedTextColor.DARK_PURPLE,
                "При уроне: подсвечивает атакующего на 5 сек + Скорость I на 3 сек",
                Map.of(Enchantment.PROTECTION, 3, Enchantment.UNBREAKING, 3), SPIDER_SENSE_KEY, forMenu);
    }

    private static ItemStack createCustomItem(Material mat, String name, NamedTextColor color, String desc,
                                              Map<Enchantment, Integer> ench, NamespacedKey key, boolean forMenu) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, color));
        if (forMenu) {
            meta.lore(List.of(Component.text(desc, NamedTextColor.GRAY),
                    Component.text("Нажмите, чтобы получить", NamedTextColor.YELLOW)));
        } else {
            meta.lore(List.of(Component.text(desc, NamedTextColor.GRAY)));
        }
        ench.forEach((e, l) -> meta.addEnchant(e, l, false));
        if (key != null) meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private void giveItem(Player p, ItemStack item) {
        if (p.getInventory().addItem(item).isEmpty()) p.sendMessage("§aПредмет добавлен в инвентарь.");
        else p.sendMessage("§cИнвентарь заполнен.");
    }
}