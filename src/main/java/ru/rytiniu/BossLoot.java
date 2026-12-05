package ru.rytiniu;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

final class BossLoot {
    private BossLoot() {}

    static List<LootEntry> roll(List<LootEntry> loot, RandomGenerator random) {
        List<LootEntry> selected = new ArrayList<>();
        Map<String, List<LootEntry>> groups = new LinkedHashMap<>();
        for (LootEntry entry : loot) {
            if (entry.guaranteed()) {
                selected.add(entry);
            } else if (entry.group().isBlank()) {
                if (random.nextInt(100) < entry.chance()) selected.add(entry);
            } else {
                groups.computeIfAbsent(entry.group(), key -> new ArrayList<>()).add(entry);
            }
        }

        for (List<LootEntry> group : groups.values()) {
            int groupChance = group.stream().mapToInt(LootEntry::chance).max().orElse(0);
            if (random.nextInt(100) >= groupChance) continue;
            int totalWeight = group.stream().mapToInt(LootEntry::chance).sum();
            if (totalWeight <= 0) continue;
            int roll = random.nextInt(totalWeight);
            for (LootEntry entry : group) {
                if (roll < entry.chance()) {
                    selected.add(entry);
                    break;
                }
                roll -= entry.chance();
            }
        }
        return selected;
    }

    static int scaledAmount(ItemStack item, double multiplier, RandomGenerator random) {
        double boundedMultiplier = Double.isFinite(multiplier)
                ? Math.max(0, Math.min(10, multiplier)) : 1.0;
        double exactAmount = item.getAmount() * boundedMultiplier;
        int amount = (int) Math.floor(exactAmount);
        if (random.nextDouble() < exactAmount - amount) amount++;
        return amount;
    }
}
