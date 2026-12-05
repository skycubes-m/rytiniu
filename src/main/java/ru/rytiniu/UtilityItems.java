package ru.rytiniu;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

final class UtilityItems {
    static final NamespacedKey PORTABLE_CRAFTER_KEY = key("portable_crafter");
    static final NamespacedKey SMITHING_CHART_KEY = key("smithing_chart");
    static final NamespacedKey GARDEN_SICKLE_KEY = key("garden_sickle");
    static final NamespacedKey MINER_SCANNER_KEY = key("miner_scanner");
    static final NamespacedKey EXPERIENCE_CRYSTAL_KEY = key("experience_crystal");
    static final NamespacedKey WEATHER_VANE_KEY = key("weather_vane");
    static final NamespacedKey BREWING_KIT_KEY = key("brewing_kit");
    static final NamespacedKey CAMP_MARKER_KEY = key("camp_marker");
    static final NamespacedKey NATURALIST_GUIDE_KEY = key("naturalist_guide");
    static final NamespacedKey FISHING_BAIT_KEY = key("fishing_bait");

    private UtilityItems() {}

    static ItemStack createPortableCrafter(boolean forMenu) {
        return create(Material.CRAFTING_TABLE, "Карманная мастерская", "Открывает верстак прямо в руках", forMenu, PORTABLE_CRAFTER_KEY);
    }

    static ItemStack createSmithingChart(boolean forMenu) {
        return create(Material.SMITHING_TABLE, "Чертёж кузнеца", "Открывает переносной кузнечный стол", forMenu, SMITHING_CHART_KEY);
    }

    static ItemStack createGardenSickle(boolean forMenu) {
        return create(Material.SHEARS, "Садовый серп", "Собирает зрелые культуры рядом и оставляет грядки засеянными", forMenu, GARDEN_SICKLE_KEY);
    }

    static ItemStack createMinerScanner(boolean forMenu) {
        return create(Material.SPYGLASS, "Геологический сканер", "Подсвечивает руды в радиусе 8 блоков", forMenu, MINER_SCANNER_KEY);
    }

    static ItemStack createExperienceCrystal(boolean forMenu) {
        return create(Material.EXPERIENCE_BOTTLE, "Кристалл знаний", "ПКМ — сразу даёт 10 уровней опыта (одноразовый)", forMenu, EXPERIENCE_CRYSTAL_KEY);
    }

    static ItemStack createWeatherVane(boolean forMenu) {
        return create(Material.CLOCK, "Погодный флюгер", "Переключает погоду: ясно → дождь → гроза → ясно", forMenu, WEATHER_VANE_KEY);
    }

    static ItemStack createBrewingKit(boolean forMenu) {
        return create(Material.BREWING_STAND, "Походная пивоварня", "Открывает переносную пивоварню", forMenu, BREWING_KIT_KEY);
    }

    static ItemStack createCampMarker(boolean forMenu) {
        return create(Material.LODESTONE, "Полевой якорь", "Одноразово устанавливает точку возрождения на месте использования", forMenu, CAMP_MARKER_KEY);
    }

    static ItemStack createNaturalistGuide(boolean forMenu) {
        return create(Material.BOOK, "Полевой определитель", "ПКМ — показывает вид, имя и здоровье существа перед тобой", forMenu, NATURALIST_GUIDE_KEY);
    }

    static ItemStack createFishingBait(boolean forMenu) {
        return create(Material.NAUTILUS_SHELL, "Приманка рыбака", "Добавляет одну случайную рыбу при успешной рыбалке (одноразовая)", forMenu, FISHING_BAIT_KEY);
    }

    private static ItemStack create(Material material, String name, String description, boolean forMenu, NamespacedKey key) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new java.util.ArrayList<>();
        lore.add(Component.text(description, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        if (forMenu) {
            lore.add(Component.empty());
            lore.add(Component.text("▶ Нажми, чтобы получить", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(AdminMenu.ITEM_ID_KEY, PersistentDataType.STRING, key.getKey());
        item.setItemMeta(meta);
        return item;
    }

    private static NamespacedKey key(String value) {
        return new NamespacedKey("rytiniu", value);
    }
}
