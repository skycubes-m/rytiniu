package ru.rytiniu;

import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

import java.util.List;

record BossDefinition(String id, String name, EntityType entityType,
                      double health, double damage, double armor,
                      int spawnIntervalTicks, int maxActive, double spawnRadius,
                      String world, double x, double y, double z,
                      boolean enabled, List<LootEntry> loot) {
    BossDefinition {
        loot = List.copyOf(loot);
    }

    Builder toBuilder() {
        return new Builder(this);
    }

    static final class Builder {
        private String id;
        private String name;
        private EntityType entityType;
        private double health;
        private double damage;
        private double armor;
        private int spawnIntervalTicks;
        private int maxActive;
        private double spawnRadius;
        private String world;
        private double x;
        private double y;
        private double z;
        private boolean enabled;
        private List<LootEntry> loot;

        Builder(BossDefinition source) {
            id = source.id;
            name = source.name;
            entityType = source.entityType;
            health = source.health;
            damage = source.damage;
            armor = source.armor;
            spawnIntervalTicks = source.spawnIntervalTicks;
            maxActive = source.maxActive;
            spawnRadius = source.spawnRadius;
            world = source.world;
            x = source.x;
            y = source.y;
            z = source.z;
            enabled = source.enabled;
            loot = source.loot;
        }

        Builder id(String value) { id = value; return this; }
        Builder name(String value) { name = value; return this; }
        Builder entityType(EntityType value) { entityType = value; return this; }
        Builder health(double value) { health = value; return this; }
        Builder damage(double value) { damage = value; return this; }
        Builder armor(double value) { armor = value; return this; }
        Builder spawnIntervalTicks(int value) { spawnIntervalTicks = value; return this; }
        Builder maxActive(int value) { maxActive = value; return this; }
        Builder spawnRadius(double value) { spawnRadius = value; return this; }
        Builder world(String value) { world = value; return this; }
        Builder position(Location location) {
            if (location.getWorld() != null) world = location.getWorld().getName();
            return position(location.getX(), location.getY(), location.getZ());
        }
        Builder position(double newX, double newY, double newZ) {
            x = newX;
            y = newY;
            z = newZ;
            return this;
        }
        Builder enabled(boolean value) { enabled = value; return this; }
        Builder loot(List<LootEntry> value) { loot = value; return this; }

        BossDefinition build() {
            return new BossDefinition(id, name, entityType, health, damage, armor,
                    spawnIntervalTicks, maxActive, spawnRadius, world, x, y, z,
                    enabled, loot);
        }
    }
}

record LootEntry(ItemStack item, int chance, String group, boolean guaranteed) {
    LootEntry(ItemStack item, int chance) {
        this(item, chance, "", false);
    }
}
