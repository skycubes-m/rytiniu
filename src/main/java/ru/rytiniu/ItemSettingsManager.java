package ru.rytiniu;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Хранилище настроек предметов (items.yml) + методы для live-редактора.
 */
public final class ItemSettingsManager {
    private final RytiniuPlugin plugin;
    private final File itemsFile;
    private final Map<String, ItemSettings> settings = new ConcurrentHashMap<>();

    public ItemSettingsManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.itemsFile = new File(plugin.getDataFolder(), "items.yml");
        if (!itemsFile.exists()) plugin.saveResource("items.yml", false);
        reload();
    }

    public void reload() {
        settings.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(itemsFile);
        ConfigurationSection root = yaml.getConfigurationSection("items");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
            if (icon == null) icon = Material.PAPER;
            ItemSettings.ItemSettingsBuilder b = ItemSettings.builder()
                    .cooldown(s.getInt("cooldown", 0))
                    .cooldownGroup(s.getString("cooldown-group", ""))
                    .radius(s.getDouble("radius", -1))
                    .enabled(s.getBoolean("enabled", true))
                    .hidden(s.getBoolean("hidden", false))
                    .permission(s.getString("permission", ""))
                    .displayName(s.getString("display-name", ""))
                    .lore(s.getStringList("lore"))
                    .rarity(s.getString("rarity", "COMMON"))
                    .category(s.getString("category", "misc"))
                    .tags(s.getStringList("tags"))
                    .maxStack(s.getInt("max-stack", 1))
                    .enchantments(readEnch(s.getConfigurationSection("enchantments")))
                    .soundUse(s.getString("sound-use", ""))
                    .particleUse(s.getString("particle-use", ""))
                    .weight(s.getInt("weight", 10))
                    .lootChance(s.getInt("loot-chance", 100));
            settings.put(id, b.build());
        }
    }

    private Map<String, Integer> readEnch(ConfigurationSection section) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (section == null) return map;
        for (String key : section.getKeys(false)) map.put(key, section.getInt(key));
        return map;
    }

    public ItemSettings get(String itemId) {
        return settings.getOrDefault(itemId, ItemSettings.defaults());
    }

    public int cooldown(String id) { return get(id).cooldown(); }
    public double radius(String id) { return get(id).radius(); }
    public boolean enabled(String id) { return get(id).enabled(); }
    public String cooldownGroup(String id) { return get(id).cooldownGroup(); }
    public boolean hidden(String id) { return get(id).hidden(); }
    public String permission(String id) { return get(id).permission(); }

    public void set(String itemId, ItemSettings value) {
        settings.put(itemId, value);
        saveAsync();
    }

    public void setCooldown(String itemId, int ticks) { set(itemId, get(itemId).withCooldown(ticks)); }
    public void setRadius(String itemId, double radius) { set(itemId, get(itemId).withRadius(radius)); }
    public void setEnabled(String itemId, boolean enabled) { set(itemId, get(itemId).withEnabled(enabled)); }
    public void setHidden(String itemId, boolean hidden) { set(itemId, get(itemId).withHidden(hidden)); }
    public void setDisplayName(String itemId, String name) { set(itemId, get(itemId).withDisplayName(name)); }
    public void setLore(String itemId, List<String> lore) { set(itemId, get(itemId).withLore(lore)); }
    public void setRarity(String itemId, String rarity) { set(itemId, get(itemId).withRarity(rarity)); }
    public void setCategory(String itemId, String category) { set(itemId, get(itemId).withCategory(category)); }
    public void setMaxStack(String itemId, int maxStack) { set(itemId, get(itemId).withMaxStack(maxStack)); }
    public void setWeight(String itemId, int weight) { set(itemId, get(itemId).withWeight(weight)); }
    public void setLootChance(String itemId, int chance) { set(itemId, get(itemId).withLootChance(chance)); }

    public void resetToDefault(String itemId) {
        settings.remove(itemId);
        saveAsync();
    }

    public void applyCooldownToAll(int ticks) {
        for (String id : settings.keySet()) {
            settings.computeIfPresent(id, (k, v) -> v.withCooldown(ticks));
        }
        saveAsync();
    }

    public Map<String, ItemSettings> all() {
        return new LinkedHashMap<>(settings);
    }

    public List<String> search(String query) {
        String q = query.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, ItemSettings> e : settings.entrySet()) {
            if (e.getKey().toLowerCase(Locale.ROOT).contains(q)
                    || e.getValue().displayName().toLowerCase(Locale.ROOT).contains(q)
                    || e.getValue().tags().stream().anyMatch(t -> t.toLowerCase(Locale.ROOT).contains(q))) {
                result.add(e.getKey());
            }
        }
        return result;
    }

    private void saveAsync() {
        plugin.getAsyncConfigSaver().updateYamlAsync(itemsFile, yaml -> {
            yaml.set("items", null);
            for (Map.Entry<String, ItemSettings> e : settings.entrySet()) {
                String base = "items." + e.getKey() + ".";
                ItemSettings s = e.getValue();
                yaml.set(base + "cooldown", s.cooldown());
                yaml.set(base + "cooldown-group", s.cooldownGroup());
                yaml.set(base + "radius", s.radius());
                yaml.set(base + "enabled", s.enabled());
                yaml.set(base + "hidden", s.hidden());
                yaml.set(base + "permission", s.permission());
                yaml.set(base + "display-name", s.displayName());
                yaml.set(base + "lore", s.lore());
                yaml.set(base + "rarity", s.rarity());
                yaml.set(base + "category", s.category());
                yaml.set(base + "tags", s.tags());
                yaml.set(base + "max-stack", s.maxStack());
                yaml.set(base + "enchantments", s.enchantments());
                yaml.set(base + "sound-use", s.soundUse());
                yaml.set(base + "particle-use", s.particleUse());
                yaml.set(base + "weight", s.weight());
                yaml.set(base + "loot-chance", s.lootChance());
            }
        });
    }

    public record ItemSettings(
            int cooldown, String cooldownGroup, double radius,
            boolean enabled, boolean hidden, String permission,
            String displayName, List<String> lore, String rarity, String category,
            List<String> tags, int maxStack, Map<String, Integer> enchantments,
            String soundUse, String particleUse, int weight, int lootChance
    ) {
        public static ItemSettings defaults() {
            return new ItemSettings(0, "", -1, true, false, "",
                    "", List.of(), "COMMON", "misc", List.of(), 1,
                    Map.of(), "", "", 10, 100);
        }

        public static ItemSettingsBuilder builder() { return new ItemSettingsBuilder(); }

        public ItemSettings withCooldown(int v) { return new ItemSettings(v, cooldownGroup, radius, enabled, hidden, permission, displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withRadius(double v) { return new ItemSettings(cooldown, cooldownGroup, v, enabled, hidden, permission, displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withEnabled(boolean v) { return new ItemSettings(cooldown, cooldownGroup, radius, v, hidden, permission, displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withHidden(boolean v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, v, permission, displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withDisplayName(String v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, v, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withLore(List<String> v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, displayName, v, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withRarity(String v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, displayName, lore, v, category, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withCategory(String v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, displayName, lore, rarity, v, tags, maxStack, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withMaxStack(int v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, displayName, lore, rarity, category, tags, v, enchantments, soundUse, particleUse, weight, lootChance); }
        public ItemSettings withWeight(int v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, v, lootChance); }
        public ItemSettings withLootChance(int v) { return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission, displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse, particleUse, weight, v); }

        public static final class ItemSettingsBuilder {
            private int cooldown = 0;
            private String cooldownGroup = "";
            private double radius = -1;
            private boolean enabled = true;
            private boolean hidden = false;
            private String permission = "";
            private String displayName = "";
            private List<String> lore = new ArrayList<>();
            private String rarity = "COMMON";
            private String category = "misc";
            private List<String> tags = new ArrayList<>();
            private int maxStack = 1;
            private Map<String, Integer> enchantments = new HashMap<>();
            private String soundUse = "";
            private String particleUse = "";
            private int weight = 10;
            private int lootChance = 100;

            public ItemSettingsBuilder cooldown(int v) { this.cooldown = v; return this; }
            public ItemSettingsBuilder cooldownGroup(String v) { this.cooldownGroup = v; return this; }
            public ItemSettingsBuilder radius(double v) { this.radius = v; return this; }
            public ItemSettingsBuilder enabled(boolean v) { this.enabled = v; return this; }
            public ItemSettingsBuilder hidden(boolean v) { this.hidden = v; return this; }
            public ItemSettingsBuilder permission(String v) { this.permission = v; return this; }
            public ItemSettingsBuilder displayName(String v) { this.displayName = v; return this; }
            public ItemSettingsBuilder lore(List<String> v) { this.lore = v; return this; }
            public ItemSettingsBuilder rarity(String v) { this.rarity = v; return this; }
            public ItemSettingsBuilder category(String v) { this.category = v; return this; }
            public ItemSettingsBuilder tags(List<String> v) { this.tags = v; return this; }
            public ItemSettingsBuilder maxStack(int v) { this.maxStack = v; return this; }
            public ItemSettingsBuilder enchantments(Map<String, Integer> v) { this.enchantments = v; return this; }
            public ItemSettingsBuilder soundUse(String v) { this.soundUse = v; return this; }
            public ItemSettingsBuilder particleUse(String v) { this.particleUse = v; return this; }
            public ItemSettingsBuilder weight(int v) { this.weight = v; return this; }
            public ItemSettingsBuilder lootChance(int v) { this.lootChance = v; return this; }

            public ItemSettings build() {
                return new ItemSettings(cooldown, cooldownGroup, radius, enabled, hidden, permission,
                        displayName, lore, rarity, category, tags, maxStack, enchantments, soundUse,
                        particleUse, weight, lootChance);
            }
        }
    }
}