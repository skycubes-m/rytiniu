package ru.rytiniu;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.function.BiFunction;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;

public final class CraftManager {
    private final JavaPlugin plugin;
    private final Map<String, CraftDef> defs = new LinkedHashMap<>();

    public record CraftDef(String id, Material icon, String name,
                           BiFunction<NamespacedKey, ItemStack, ShapedRecipe> recipeBuilder) {}

    public CraftManager(JavaPlugin plugin) {
        this.plugin = plugin;

        defs.put("wind_blade", new CraftDef("wind_blade", Material.DIAMOND_SWORD, "Клинок Вихря",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" D ", " D ", " W ");
                r.setIngredient('D', Material.DIAMOND);
                r.setIngredient('W', Material.WIND_CHARGE);
                return r;
            }));
        defs.put("sky_shield", new CraftDef("sky_shield", Material.SHIELD, "Щит Небес",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape("III", "IEI", " I ");
                r.setIngredient('I', Material.IRON_INGOT);
                r.setIngredient('E', Material.ELYTRA);
                return r;
            }));
        defs.put("thunder_staff", new CraftDef("thunder_staff", Material.STICK, "Посох Грома",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" C ", " L ", " S ");
                r.setIngredient('C', Material.COPPER_BLOCK);
                r.setIngredient('L', Material.LIGHTNING_ROD);
                r.setIngredient('S', Material.STICK);
                return r;
            }));
        defs.put("fire_trail_blade", new CraftDef("fire_trail_blade", Material.GOLDEN_SWORD, "Клинок Огненного Следа",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" F ", " S ", " B ");
                r.setIngredient('F', Material.FLINT_AND_STEEL);
                r.setIngredient('S', Material.GOLDEN_SWORD);
                r.setIngredient('B', Material.BLAZE_POWDER);
                return r;
            }));
        defs.put("vortex_mace", new CraftDef("vortex_mace", Material.MACE, "Вихревой Молот",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" N ", " N ", " S ");
                r.setIngredient('N', Material.NETHERITE_INGOT);
                r.setIngredient('S', Material.BREEZE_ROD);
                return r;
            }));
        defs.put("shadow_web", new CraftDef("shadow_web", Material.COBWEB, "Паутина Теней",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" S ", "SWS", " S ");
                r.setIngredient('S', Material.STRING);
                r.setIngredient('W', Material.BLACK_DYE);
                return r;
            }));
        defs.put("tide_staff", new CraftDef("tide_staff", Material.PRISMARINE_SHARD, "Посох Прилива",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" P ", " P ", " S ");
                r.setIngredient('P', Material.PRISMARINE_SHARD);
                r.setIngredient('S', Material.STICK);
                return r;
            }));
        defs.put("vortex_scroll", new CraftDef("vortex_scroll", Material.PAPER, "Свиток Вихря",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" P ", "PWP", " P ");
                r.setIngredient('P', Material.PAPER);
                r.setIngredient('W', Material.WIND_CHARGE);
                return r;
            }));
        defs.put("dark_orb", new CraftDef("dark_orb", Material.ENDER_EYE, "Сфера Тьмы",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" O ", "OEO", " O ");
                r.setIngredient('O', Material.OBSIDIAN);
                r.setIngredient('E', Material.ENDER_EYE);
                return r;
            }));
        defs.put("life_seed", new CraftDef("life_seed", Material.WHEAT_SEEDS, "Семя Жизни",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" S ", "SBS", " S ");
                r.setIngredient('S', Material.OAK_SAPLING);
                r.setIngredient('B', Material.BONE_MEAL);
                return r;
            }));
        defs.put("fate_link", new CraftDef("fate_link", Material.LEAD, "Нить Судьбы",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" S ", "SES", " S ");
                r.setIngredient('S', Material.STRING);
                r.setIngredient('E', Material.ENDER_PEARL);
                return r;
            }));
        defs.put("fate_lasso", new CraftDef("fate_lasso", Material.LEAD, "Лассо связи",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape("LL ", "L E", "  L");
                r.setIngredient('L', Material.LEAD);
                r.setIngredient('E', Material.ENDER_PEARL);
                return r;
            }));
        defs.put("wind_burst", new CraftDef("wind_burst", Material.BREEZE_ROD, "Порыв Ветра",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" B ", "BRB", " B ");
                r.setIngredient('B', Material.BREEZE_ROD);
                r.setIngredient('R', Material.RABBIT_FOOT);
                return r;
            }));
        defs.put("bottle_of_wind", new CraftDef("bottle_of_wind", Material.HONEY_BOTTLE, "Бутылёк Ветра",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" G ", "GHG", " G ");
                r.setIngredient('G', Material.GLASS_BOTTLE);
                r.setIngredient('H', Material.HONEY_BLOCK);
                return r;
            }));
        defs.put("wind_powder", new CraftDef("wind_powder", Material.BLAZE_POWDER, "Порох Ветра",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" B ", "BFB", " B ");
                r.setIngredient('B', Material.BLAZE_POWDER);
                r.setIngredient('F', Material.FEATHER);
                return r;
            }));
        defs.put("frost_orb", new CraftDef("frost_orb", Material.SNOWBALL, "Ледяная сфера",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" I ", "ISI", " I ");
                r.setIngredient('I', Material.PACKED_ICE);
                r.setIngredient('S', Material.SNOWBALL);
                return r;
            }));
        defs.put("life_totem", new CraftDef("life_totem", Material.TOTEM_OF_UNDYING, "Тотем жизни",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" G ", "GTG", " G ");
                r.setIngredient('G', Material.GOLD_INGOT);
                r.setIngredient('T', Material.TOTEM_OF_UNDYING);
                return r;
            }));
        defs.put("hunter_eye", new CraftDef("hunter_eye", Material.GLOWSTONE_DUST, "Светяшка",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" S ", "AEA", " S ");
                r.setIngredient('S', Material.STRING);
                r.setIngredient('A', Material.AMETHYST_SHARD);
                r.setIngredient('E', Material.GLOWSTONE_DUST);
                return r;
            }));
        defs.put("star_dash", new CraftDef("star_dash", Material.ECHO_SHARD, "Звёздный рывок",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape("FNF", "NEN", "FNF");
                r.setIngredient('F', Material.FEATHER);
                r.setIngredient('N', Material.AMETHYST_SHARD);
                r.setIngredient('E', Material.ECHO_SHARD);
                return r;
            }));
        defs.put("devourer_blade", new CraftDef("devourer_blade", Material.NETHERITE_SWORD, "Клинок Пожирателя",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" NS", " NS", " E ");
                r.setIngredient('N', Material.NETHERITE_INGOT);
                r.setIngredient('S', Material.GHAST_TEAR);
                r.setIngredient('E', Material.NETHERITE_SWORD);
                return r;
            }));
        defs.put("berserker_heart", new CraftDef("berserker_heart", Material.HEART_OF_THE_SEA, "Сердце Берсерка",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape("BGB", "GNG", "BGB");
                r.setIngredient('B', Material.BLAZE_POWDER);
                r.setIngredient('G', Material.GOLD_INGOT);
                r.setIngredient('N', Material.NETHER_STAR);
                return r;
            }));
        defs.put("singularity_orb", new CraftDef("singularity_orb", Material.ECHO_SHARD, "Сфера Сингулярности",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" O ", "OEO", " O ");
                r.setIngredient('O', Material.CRYING_OBSIDIAN);
                r.setIngredient('E', Material.ECHO_SHARD);
                return r;
            }));
        defs.put("rift_sigil", new CraftDef("rift_sigil", Material.AMETHYST_SHARD, "Печать Разлома",
            (key, result) -> {
                ShapedRecipe r = new ShapedRecipe(key, result);
                r.shape(" A ", "AEA", " A ");
                r.setIngredient('A', Material.AMETHYST_SHARD);
                r.setIngredient('E', Material.ENDER_PEARL);
                return r;
            }));
    }

    public Map<String, CraftDef> getDefs() { return defs; }
    public CraftDef getDef(String id) { return defs.get(id); }

    public boolean isEnabled(String craftId) {
        return plugin.getConfig().getBoolean("crafts." + craftId, true);
    }

    public void setEnabled(String craftId, boolean enabled) {
        plugin.getConfig().set("crafts." + craftId, enabled);
        plugin.saveConfigAsync();
        if (enabled) register(craftId);
        else unregister(craftId);
    }

    public void registerAll() {
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            for (String id : new ArrayList<>(defs.keySet())) {
                if (isEnabled(id)) registerNow(id);
            }
        });
    }

    public void register(String craftId) {
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> registerNow(craftId));
    }

    private void registerNow(String craftId) {
        CraftDef def = defs.get(craftId);
        if (def == null) return;
        NamespacedKey key = new NamespacedKey(plugin, craftId);
        plugin.getServer().removeRecipe(key);
        ItemStack result = getResult(craftId);
        if (result == null) return;
        ShapedRecipe recipe = def.recipeBuilder().apply(key, result);
        plugin.getServer().addRecipe(recipe);
    }

    private ItemStack getResult(String id) {
        return switch (id) {
            case "wind_blade" -> AdminMenu.createWindBlade(false);
            case "sky_shield" -> AdminMenu.createSkyShield(false);
            case "thunder_staff" -> AdminMenu.createThunderStaff(false);
            case "fire_trail_blade" -> AdminMenu.createFireTrailBlade(false);
            case "vortex_mace" -> AdminMenu.createVortexMace(false);
            case "shadow_web" -> AdminMenu.createShadowWeb(false);
            case "tide_staff" -> AdminMenu.createTideStaff(false);
            case "vortex_scroll" -> AdminMenu.createVortexScroll(false);
            case "dark_orb" -> AdminMenu.createDarkOrb(false);
            case "life_seed" -> AdminMenu.createLifeSeed(false);
            case "fate_link" -> AdminMenu.createFateLink(false);
            case "wind_burst" -> AdminMenu.createWindBurst(false);
            case "bottle_of_wind" -> AdminMenu.createBottleOfWind(false);
            case "wind_powder" -> AdminMenu.createWindPowder(false);
            case "frost_orb" -> AdminMenu.createFrostOrb(false);
            case "life_totem" -> AdminMenu.createLifeTotem(false);
            case "hunter_eye" -> AdminMenu.createHunterEye(false);
            case "star_dash" -> AdminMenu.createStarDash(false);
            case "devourer_blade" -> AdminMenu.createDevourerBlade(false);
            case "berserker_heart" -> AdminMenu.createBerserkerHeart(false);
            case "singularity_orb" -> AdminMenu.createSingularityOrb(false);
            case "rift_sigil" -> AdminMenu.createRiftSigil(false);
            case "fate_lasso" -> AdminMenu.createFateLasso(false);
            default -> null;
        };
    }

    public void unregister(String craftId) {
        Bukkit.getGlobalRegionScheduler().run(plugin,
                task -> plugin.getServer().removeRecipe(new NamespacedKey(plugin, craftId)));
    }

    public void unregisterAll() {
        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            for (String id : new ArrayList<>(defs.keySet())) {
                plugin.getServer().removeRecipe(new NamespacedKey(plugin, id));
            }
        });
    }
}