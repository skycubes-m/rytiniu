package ru.rytiniu;

import net.kyori.adventure.text.format.NamedTextColor;

public enum ItemRarity {
    COMMON("Обычный", NamedTextColor.GRAY, 55),
    UNCOMMON("Необычный", NamedTextColor.GREEN, 12),
    RARE("Редкий", NamedTextColor.AQUA, 25),
    EPIC("Эпический", NamedTextColor.LIGHT_PURPLE, 7),
    LEGENDARY("Легендарный", NamedTextColor.GOLD, 1);

    private final String displayName;
    private final NamedTextColor color;
    private final int weight;

    ItemRarity(String displayName, NamedTextColor color, int weight) {
        this.displayName = displayName;
        this.color = color;
        this.weight = weight;
    }

    public String displayName() { return displayName; }
    public NamedTextColor color() { return color; }
    public int weight() { return weight; }

    public static ItemRarity fromId(String id) {
        try {
            return valueOf(id.toUpperCase(java.util.Locale.ROOT));
        } catch (Exception ignored) {
            return COMMON;
        }
    }
}
