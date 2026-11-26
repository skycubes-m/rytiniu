package ru.rytiniu;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;

public final class CraftManager {
    private final JavaPlugin plugin;
    private final Map<String, NamespacedKey> keys = new HashMap<>();

    public CraftManager(JavaPlugin plugin) {
        this.plugin = plugin;
        keys.put("wind_blade", new NamespacedKey(plugin, "wind_blade"));
        keys.put("sky_shield", new NamespacedKey(plugin, "sky_shield"));
        keys.put("thunder_staff", new NamespacedKey(plugin, "thunder_staff"));
        keys.put("fire_trail_blade", new NamespacedKey(plugin, "fire_trail_blade"));
        keys.put("vortex_mace", new NamespacedKey(plugin, "vortex_mace"));
        keys.put("shadow_web", new NamespacedKey(plugin, "shadow_web"));
        keys.put("tide_staff", new NamespacedKey(plugin, "tide_staff"));
        keys.put("vortex_scroll", new NamespacedKey(plugin, "vortex_scroll"));
        keys.put("dark_orb", new NamespacedKey(plugin, "dark_orb"));
        keys.put("life_seed", new NamespacedKey(plugin, "life_seed"));
    }

    public boolean isEnabled(String craftId) {
        return plugin.getConfig().getBoolean("crafts." + craftId, true);
    }

    public void setEnabled(String craftId, boolean enabled) {
        plugin.getConfig().set("crafts." + craftId, enabled);
        plugin.saveConfig();
        if (enabled) register(craftId);
        else unregister(craftId);
    }

    public void registerAll() {
        for (String id : keys.keySet()) {
            if (isEnabled(id)) register(id);
        }
    }

    public void register(String craftId) {
        NamespacedKey key = keys.get(craftId);
        if (key == null) return;
        plugin.getServer().removeRecipe(key);

        ShapedRecipe recipe;
        switch (craftId) {
            case "wind_blade" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createWindBlade(false));
                recipe.shape(" D ", " D ", " W ");
                recipe.setIngredient('D', Material.DIAMOND);
                recipe.setIngredient('W', Material.WIND_CHARGE);
            }
            case "sky_shield" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createSkyShield(false));
                recipe.shape("III", "IEI", " I ");
                recipe.setIngredient('I', Material.IRON_INGOT);
                recipe.setIngredient('E', Material.ELYTRA);
            }
            case "thunder_staff" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createThunderStaff(false));
                recipe.shape(" C ", " L ", " S ");
                recipe.setIngredient('C', Material.COPPER_BLOCK);
                recipe.setIngredient('L', Material.LIGHTNING_ROD);
                recipe.setIngredient('S', Material.STICK);
            }
            case "fire_trail_blade" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createFireTrailBlade(false));
                recipe.shape(" G ", " G ", " S ");
                recipe.setIngredient('G', Material.GOLD_INGOT);
                recipe.setIngredient('S', Material.STICK);
            }
            case "vortex_mace" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createVortexMace(false));
                recipe.shape(" N ", " N ", " S ");
                recipe.setIngredient('N', Material.NETHERITE_INGOT);
                recipe.setIngredient('S', Material.BREEZE_ROD);
            }
            case "shadow_web" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createShadowWeb(false));
                recipe.shape(" S ", "SWS", " S ");
                recipe.setIngredient('S', Material.STRING);
                recipe.setIngredient('W', Material.BLACK_DYE);
            }
            case "tide_staff" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createTideStaff(false));
                recipe.shape(" P ", " P ", " S ");
                recipe.setIngredient('P', Material.PRISMARINE_SHARD);
                recipe.setIngredient('S', Material.STICK);
            }
            case "vortex_scroll" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createVortexScroll(false));
                recipe.shape(" P ", "PWP", " P ");
                recipe.setIngredient('P', Material.PAPER);
                recipe.setIngredient('W', Material.WIND_CHARGE);
            }
            case "dark_orb" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createDarkOrb(false));
                recipe.shape(" O ", "OEO", " O ");
                recipe.setIngredient('O', Material.OBSIDIAN);
                recipe.setIngredient('E', Material.ENDER_EYE);
            }
            case "life_seed" -> {
                recipe = new ShapedRecipe(key, AdminMenu.createLifeSeed(false));
                recipe.shape(" S ", "SBS", " S ");
                recipe.setIngredient('S', Material.OAK_SAPLING);
                recipe.setIngredient('B', Material.BONE_MEAL);
            }
            default -> { return; }
        }
        plugin.getServer().addRecipe(recipe);
    }

    public void unregister(String craftId) {
        NamespacedKey key = keys.get(craftId);
        if (key != null) plugin.getServer().removeRecipe(key);
    }

    public void unregisterAll() {
        for (NamespacedKey key : keys.values()) {
            plugin.getServer().removeRecipe(key);
        }
    }
}