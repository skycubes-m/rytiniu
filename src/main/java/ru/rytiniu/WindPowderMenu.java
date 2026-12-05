package ru.rytiniu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

public class WindPowderMenu implements Listener, InventoryHolder {
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final Inventory inventory;
    private final Player player;
    private final ItemStack targetItem;
    private final boolean isOffHand;
    private RytiniuPlugin plugin;
    private final Map<Integer, Enchantment> slotToEnch = new HashMap<>();

    /** Пустой экземпляр для регистрации слушателя. */
    public WindPowderMenu() {
        this.inventory = Bukkit.createInventory(this, 9, Component.text("Пусто"));
        this.player = null;
        this.targetItem = null;
        this.isOffHand = false;
    }

    public WindPowderMenu(RytiniuPlugin plugin) {
        this();
        this.plugin = plugin;
    }

    public WindPowderMenu(Player player, ItemStack targetItem, boolean isOffHand) {
        this.player = player;
        this.targetItem = targetItem;
        this.isOffHand = isOffHand;

        String itemName = targetItem.getType().translationKey();
        Component title = Component.text("✦ Улучшение: ")
                .append(Component.translatable(itemName))
                .append(Component.text(" ✦"))
                .color(NamedTextColor.DARK_AQUA);

        this.inventory = Bukkit.createInventory(this, 54, title);

        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fm = filler.getItemMeta();
        if (fm != null) {
            fm.itemName(Component.text(" "));
            filler.setItemMeta(fm);
        }
        for (int i = 0; i < 54; i++) inventory.setItem(i, filler.clone());
        for (int slot : List.of(0, 1, 2, 3, 4, 5, 6, 7, 8,
                9, 17, 18, 26, 27, 35, 36, 44, 45, 46, 47, 48, 50, 51, 52, 53)) {
            ItemStack border = new ItemStack(Material.CYAN_STAINED_GLASS_PANE);
            ItemMeta borderMeta = border.getItemMeta();
            if (borderMeta != null) {
                borderMeta.itemName(Component.text(" "));
                border.setItemMeta(borderMeta);
            }
            inventory.setItem(slot, border);
        }

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.itemName(Component.text("← Отмена", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
            back.setItemMeta(backMeta);
        }
        inventory.setItem(49, back);

        ItemMeta meta = targetItem.getItemMeta();
        if (meta == null) return;

        int index = 0;
        for (Map.Entry<Enchantment, Integer> e : meta.getEnchants().entrySet()) {
            if (index >= CONTENT_SLOTS.length) break;
            int slot = CONTENT_SLOTS[index++];

            Enchantment ench = e.getKey();
            int lvl = e.getValue();
            int max = ench.getMaxLevel();
            boolean isMax = lvl >= max;

            ItemStack icon = new ItemStack(Material.ENCHANTED_BOOK);
            ItemMeta im = icon.getItemMeta();
            if (im != null) {
                im.itemName(Component.text(enchName(ench),
                                isMax ? NamedTextColor.RED : NamedTextColor.GREEN)
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(Component.text("Уровень: " + lvl, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("Максимум: " + max, NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));

                if (isMax) {
                    lore.add(Component.text("Максимум!", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
                } else {
                    lore.add(Component.text("▶ Улучшить до " + (lvl + 1), NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
                }

                im.lore(lore);
                icon.setItemMeta(im);
            }

            inventory.setItem(slot, icon);
            slotToEnch.put(slot, ench);
        }
    }

    private static String enchName(Enchantment enchantment) {
        return switch (enchantment.getKey().getKey()) {
            case "sharpness" -> "Острота";
            case "protection" -> "Защита";
            case "fire_aspect" -> "Заговор огня";
            case "unbreaking" -> "Неразрушимость";
            case "efficiency" -> "Эффективность";
            case "fortune" -> "Удача";
            case "silk_touch" -> "Шёлковое касание";
            case "looting" -> "Добыча";
            case "power" -> "Сила";
            case "punch" -> "Отдача";
            case "flame" -> "Воспламенение";
            case "infinity" -> "Бесконечность";
            case "feather_falling" -> "Невесомость";
            case "thorns" -> "Шипы";
            case "respiration" -> "Подводное дыхание";
            case "aqua_affinity" -> "Родство с водой";
            case "depth_strider" -> "Подводник";
            case "frost_walker" -> "Ледоход";
            case "soul_speed" -> "Скорость души";
            case "swift_sneak" -> "Быстрое скрывание";
            case "mending" -> "Починка";
            case "density" -> "Плотность";
            case "breach" -> "Пробивание";
            case "wind_burst" -> "Взрыв ветра";
            case "channeling" -> "Громовержец";
            case "loyalty" -> "Верность";
            case "impaling" -> "Пронзание";
            case "riptide" -> "Тягун";
            case "multishot" -> "Мультизалп";
            case "piercing" -> "Пронзающая стрела";
            case "quick_charge" -> "Быстрая перезарядка";
            default -> enchantment.getKey().getKey();
        };
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (plugin != null && event.getView().getTopInventory().getHolder() instanceof WindPowderMenu menu) {
            Player player = event.getWhoClicked() instanceof Player target ? target : null;
            plugin.getErrorLogManager().runItemAction(menu.targetItem, "wind_powder_menu",
                    player, () -> handleClick(event));
            return;
        }
        handleClick(event);
    }

    private void handleClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof WindPowderMenu menu)) return;
        // Всегда отменяем, чтобы нельзя было шифт-кликом закинуть предмет в верхний инвентарь
        event.setCancelled(true);
        if (menu.player == null || menu.targetItem == null) return;
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(menu.inventory)) return;
        if (!(event.getWhoClicked() instanceof Player p) || !p.equals(menu.player)) return;

        int slot = event.getRawSlot();
        if (slot == 49) {
            p.closeInventory();
            return;
        }
        Enchantment ench = menu.slotToEnch.get(slot);
        if (ench == null) return;

        // Проверяем, что предмет всё ещё в руке
        ItemStack current = menu.isOffHand
                ? p.getInventory().getItemInOffHand()
                : p.getInventory().getItemInMainHand();
        if (!current.isSimilar(menu.targetItem)) {
            p.sendMessage(Component.text("Предмет исчез из руки.", NamedTextColor.RED));
            p.closeInventory();
            return;
        }

        ItemMeta meta = current.getItemMeta();
        if (meta == null) return;

        int cur = meta.getEnchantLevel(ench);
        if (cur >= ench.getMaxLevel()) {
            p.sendMessage(Component.text("Это зачарование уже максимального уровня.", NamedTextColor.RED));
            return;
        }

        ItemStack powder = null;
        int powderSlot = -1;
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (it != null && it.getItemMeta() != null
                    && it.getItemMeta().getPersistentDataContainer()
                    .has(AdminMenu.WIND_POWDER_KEY)) {
                powder = it;
                powderSlot = i;
                break;
            }
        }

        if (powder == null) {
            p.sendMessage(Component.text("У вас нет Пороха Ветра!", NamedTextColor.RED));
            p.closeInventory();
            return;
        }

        meta.addEnchant(ench, cur + 1, true);
        current.setItemMeta(meta);
        if (menu.isOffHand) p.getInventory().setItemInOffHand(current);
        else p.getInventory().setItemInMainHand(current);

        if (powder.getAmount() > 1) {
            powder.setAmount(powder.getAmount() - 1);
        } else {
            p.getInventory().setItem(powderSlot, new ItemStack(Material.AIR));
        }

        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f);
        p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1, 0), 30, .5, .5, .5, 1);
        p.sendMessage(Component.text("Улучшено: " + ench.getKey().getKey() + " → " + (cur + 1), NamedTextColor.GREEN));

        p.closeInventory();
    }
}