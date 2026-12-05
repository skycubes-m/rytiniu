package ru.rytiniu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

public final class DonorKitMenu implements Listener, InventoryHolder {
    private static final long DAILY_COOLDOWN_MILLIS = 24 * 60 * 60 * 1000L;
    private final RytiniuPlugin plugin;
    private final Inventory inventory;
    private final Map<String, DonorKit> kits = new LinkedHashMap<>();
    private final Map<Integer, DonorKit> displayedKits = new LinkedHashMap<>();

    public record DonorKit(String id, String name, Material icon, String permission,
                           long cooldownMillis, List<ItemStack> rewards) {}

    DonorKitMenu(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.inventory = Bukkit.createInventory(this, 54,
                Component.text("✦ Донат-наборы Rytiniu ✦", NamedTextColor.GOLD));
        registerKit("donate", "Донат-набор", Material.NETHERITE_CHESTPLATE,
                "rytiniu.kit.donate", DAILY_COOLDOWN_MILLIS, createDonateRewards());
        registerKit("warrior", "Набор Воина", Material.NETHERITE_SWORD,
                "rytiniu.kit.warrior", DAILY_COOLDOWN_MILLIS, createWarriorRewards());
        registerKit("archer", "Набор Лучника", Material.BOW,
                "rytiniu.kit.archer", DAILY_COOLDOWN_MILLIS, createArcherRewards());
        registerKit("mage", "Набор Мага", Material.ENCHANTED_BOOK,
                "rytiniu.kit.mage", DAILY_COOLDOWN_MILLIS, createMageRewards());
        registerKit("explorer", "Набор Исследователя", Material.COMPASS,
                "rytiniu.kit.explorer", DAILY_COOLDOWN_MILLIS, createExplorerRewards());
        refresh();
    }

    public void registerKit(String id, String name, Material icon, String permission,
                            long cooldownMillis, List<ItemStack> rewards) {
        if (id == null || !id.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Invalid kit id: " + id);
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Kit name must not be blank");
        if (permission == null || permission.isBlank()) throw new IllegalArgumentException("Kit permission must not be blank");
        if (cooldownMillis < 0) throw new IllegalArgumentException("Kit cooldown must not be negative");
        if (rewards == null || rewards.isEmpty()) throw new IllegalArgumentException("Kit rewards must not be empty");
        List<ItemStack> copies = rewards.stream().map(ItemStack::clone).toList();
        kits.put(id, new DonorKit(id, name, icon, permission, cooldownMillis, copies));
        refresh();
    }

    public void open(Player player) {
        refresh();
        player.openInventory(inventory);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() != this) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        DonorKit kit = displayedKits.get(event.getRawSlot());
        if (kit == null) return;
        boolean isAdmin = player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION);
        if (!isAdmin && !player.hasPermission(kit.permission())) {
            player.sendMessage("§cНет доступа к набору. Требуется: " + kit.permission());
            return;
        }

        String claimPath = "kits.last-claim." + kit.id() + "." + player.getUniqueId();
        long now = System.currentTimeMillis();
        long lastClaim = plugin.getConfig().getLong(claimPath);
        long remaining = kit.cooldownMillis() - (now - lastClaim);
        if (!isAdmin && remaining > 0) {
            player.sendMessage("§cНабор будет доступен через " + formatRemaining(remaining) + ".");
            return;
        }

        for (ItemStack reward : kit.rewards()) {
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(reward.clone());
            overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
        }
        if (!isAdmin && kit.cooldownMillis() > 0) {
            plugin.getConfig().set(claimPath, now);
            plugin.saveConfigAsync();
        }
        player.sendMessage("§aНабор «" + kit.name() + "» получен.");
    }

    private void refresh() {
        inventory.clear();
        displayedKits.clear();
        for (DonorKit kit : kits.values()) {
            if (displayedKits.size() >= inventory.getSize()) {
                plugin.getLogger().warning("Kit menu is full; kit not displayed: " + kit.id());
                break;
            }
            int slot = displayedKits.size();
            ItemStack icon = new ItemStack(kit.icon());
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                List<Component> lore = new ArrayList<>();
                lore.add(Component.text("Наград: " + kit.rewards().size(), NamedTextColor.GRAY));
                lore.add(Component.text("Право: " + kit.permission(), NamedTextColor.DARK_GRAY));
                lore.add(Component.text(kit.cooldownMillis() == 0 ? "Без перезарядки" : "Перезарядка: "
                        + formatRemaining(kit.cooldownMillis()), NamedTextColor.YELLOW));
                lore.add(Component.empty());
                lore.add(Component.text("▶ Нажми, чтобы забрать", NamedTextColor.GREEN));
                meta.itemName(Component.text(kit.name(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                icon.setItemMeta(meta);
            }
            inventory.setItem(slot, icon);
            displayedKits.put(slot, kit);
        }
    }

    private List<ItemStack> createDonateRewards() {
        return List.of(
                donorArmor(Material.NETHERITE_HELMET, "Шлем Владыки", Enchantment.PROTECTION, 6,
                        Enchantment.RESPIRATION, 5, Enchantment.AQUA_AFFINITY, 1),
                donorArmor(Material.NETHERITE_CHESTPLATE, "Кираса Владыки", Enchantment.PROTECTION, 6,
                        Enchantment.THORNS, 5, Enchantment.UNBREAKING, 10),
                donorArmor(Material.NETHERITE_LEGGINGS, "Поножи Владыки", Enchantment.PROTECTION, 6,
                        Enchantment.SWIFT_SNEAK, 5, Enchantment.UNBREAKING, 10),
                donorArmor(Material.NETHERITE_BOOTS, "Сапоги Владыки", Enchantment.PROTECTION, 6,
                        Enchantment.FEATHER_FALLING, 8, Enchantment.DEPTH_STRIDER, 5)
        );
    }

    private List<ItemStack> createWarriorRewards() {
        return List.of(
                donorArmor(Material.NETHERITE_HELMET, "Шлем Воина", Enchantment.PROTECTION, 5,
                        Enchantment.RESPIRATION, 3, Enchantment.UNBREAKING, 5),
                donorArmor(Material.NETHERITE_CHESTPLATE, "Кираса Воина", Enchantment.PROTECTION, 5,
                        Enchantment.THORNS, 3, Enchantment.UNBREAKING, 5),
                donorArmor(Material.NETHERITE_LEGGINGS, "Поножи Воина", Enchantment.PROTECTION, 5,
                        Enchantment.SWIFT_SNEAK, 3, Enchantment.UNBREAKING, 5),
                donorArmor(Material.NETHERITE_BOOTS, "Сапоги Воина", Enchantment.PROTECTION, 5,
                        Enchantment.FEATHER_FALLING, 4, Enchantment.UNBREAKING, 5),
                enchantedWeapon(Material.NETHERITE_SWORD, "Меч Воина", "Набор воина",
                        Enchantment.SHARPNESS, 6)
        );
    }

    private List<ItemStack> createArcherRewards() {
        return List.of(
                donorArmor(Material.LEATHER_HELMET, "Капюшон Лучника", Enchantment.PROTECTION, 4,
                        Enchantment.PROJECTILE_PROTECTION, 5, Enchantment.UNBREAKING, 5),
                donorArmor(Material.LEATHER_CHESTPLATE, "Пончо Лучника", Enchantment.PROTECTION, 4,
                        Enchantment.PROJECTILE_PROTECTION, 5, Enchantment.UNBREAKING, 5),
                enchantedWeapon(Material.BOW, "Лук Лучника", "Набор лучника",
                        Enchantment.POWER, 5),
                enchantedWeapon(Material.CROSSBOW, "Арбалет Лучника", "Набор лучника",
                        Enchantment.PIERCING, 4)
        );
    }

    private List<ItemStack> createMageRewards() {
        return List.of(
                donorArmor(Material.NETHERITE_HELMET, "Мистический капюшон", Enchantment.PROTECTION, 4,
                        Enchantment.THORNS, 2, Enchantment.UNBREAKING, 5),
                AdminMenu.createPhoenixFeather(false),
                AdminMenu.createAuroraTotem(false),
                AdminMenu.createSingularityOrb(false)
        );
    }

    private List<ItemStack> createExplorerRewards() {
        ItemStack boots = donorArmor(Material.NETHERITE_BOOTS, "Сапоги Исследователя",
                Enchantment.FEATHER_FALLING, 5, Enchantment.DEPTH_STRIDER, 5, Enchantment.UNBREAKING, 5);
        return List.of(
                boots,
                AdminMenu.createStarDash(false),
                AdminMenu.createVortexScroll(false),
                AdminMenu.createBottleOfWind(false),
                UtilityItems.createCampMarker(false)
        );
    }

    private ItemStack enchantedWeapon(Material material, String name, String loreText,
                                      Enchantment enchantment, int level) {
        ItemStack weapon = new ItemStack(material);
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return weapon;
        meta.itemName(Component.text(name, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text(loreText, NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.addEnchant(enchantment, level, true);
        meta.addEnchant(Enchantment.UNBREAKING, 5, true);
        meta.addEnchant(Enchantment.MENDING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        weapon.setItemMeta(meta);
        return weapon;
    }

    private ItemStack donorArmor(Material material, String name, Enchantment first, int firstLevel,
                                 Enchantment second, int secondLevel, Enchantment third, int thirdLevel) {
        ItemStack armor = new ItemStack(material);
        ItemMeta meta = armor.getItemMeta();
        if (meta == null) return armor;
        meta.itemName(Component.text(name, NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("Эксклюзивная донатная броня", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false)));
        meta.addEnchant(first, firstLevel, true);
        meta.addEnchant(second, secondLevel, true);
        meta.addEnchant(third, thirdLevel, true);
        meta.addEnchant(Enchantment.MENDING, 1, true);
        meta.addEnchant(Enchantment.UNBREAKING, 10, true);
        meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "donate_armor"), PersistentDataType.BYTE, (byte) 1);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        armor.setItemMeta(meta);
        return armor;
    }

    private String formatRemaining(long millis) {
        long seconds = Math.max(1, (millis + 999) / 1000);
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        if (days > 0) return days + " д. " + hours + " ч.";
        if (hours > 0) return hours + " ч. " + minutes + " мин.";
        return Math.max(1, minutes) + " мин.";
    }
}
