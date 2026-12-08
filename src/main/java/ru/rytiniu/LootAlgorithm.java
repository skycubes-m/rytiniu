package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class LootAlgorithm {

    public enum Type {
        WEIGHTED,           // Базовый
        PITY,               // Гарант после N неудач
        PROGRESSIVE_LUCK    // Шанс растет с каждой неудачей
    }

    private final Type type;
    
    // Настройки Pity (из JS: pityThreshold = 10)
    private final int pityThreshold = 10;
    private final ItemRarity guaranteedRarity = ItemRarity.LEGENDARY;
    
    // Настройки Progressive Luck (из JS: base=0.15, boost=0.10, cycle=3, max=0.80)
    private final double baseChance = 0.15;
    private final double boostPerCycle = 0.10;
    private final int cycleLength = 3;
    private final double maxChance = 0.80;

    public LootAlgorithm(Type type) {
        this.type = type;
    }

    /**
     * @param entries список наград
     * @param history сколько открытий прошло с последнего редкого предмета
     */
    public LootEntry roll(List<LootEntry> entries, int history) {
        return switch (type) {
            case WEIGHTED -> weightedRoll(entries);
            case PITY -> pityRoll(entries, history);
            case PROGRESSIVE_LUCK -> progressiveLuckRoll(entries, history);
        };
    }

    private LootEntry weightedRoll(List<LootEntry> entries) {
        int total = entries.stream().mapToInt(LootEntry::weight).sum();
        if (total <= 0) return null;
        int roll = ThreadLocalRandom.current().nextInt(total);
        for (LootEntry entry : entries) {
            if (entry.weight() <= 0) continue;
            if (roll < entry.weight()) return entry;
            roll -= entry.weight();
        }
        return null;
    }

    private LootEntry pityRoll(List<LootEntry> entries, int openingsSinceLegendary) {
        List<LootEntry> legendary = new ArrayList<>();
        for (LootEntry e : entries) {
            if (e.rarity().ordinal() >= guaranteedRarity.ordinal()) legendary.add(e);
        }

        // Если достигли порога — даем только из гарантированных (Legendary)
        if (!legendary.isEmpty() && openingsSinceLegendary >= pityThreshold) {
            return weightedRoll(legendary);
        }
        return weightedRoll(entries);
    }

    private LootEntry progressiveLuckRoll(List<LootEntry> entries, int openingsSinceRare) {
        List<LootEntry> rare = new ArrayList<>();
        List<LootEntry> common = new ArrayList<>();
        
        for (LootEntry e : entries) {
            if (e.rarity().ordinal() >= ItemRarity.RARE.ordinal()) rare.add(e);
            else common.add(e);
        }

        if (rare.isEmpty()) return weightedRoll(entries);

        // Считаем шанс: базовый + буст за каждые 3 открытия
        int cycles = openingsSinceRare / cycleLength;
        double currentChance = Math.min(baseChance + (cycles * boostPerCycle), maxChance);

        if (ThreadLocalRandom.current().nextDouble() < currentChance) {
            return weightedRoll(rare);
        }
        return common.isEmpty() ? weightedRoll(entries) : weightedRoll(common);
    }
}