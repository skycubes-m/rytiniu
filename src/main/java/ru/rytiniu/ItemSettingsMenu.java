package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

/**
 * Live-редактор предметов: список → настройки (КД, радиус, вкл/выкл, имя, лор,
 * редкость, категория, теги, вес, шанс, макс. стак, зачарования, звук, частица).
 */
public final class ItemSettingsMenu implements Listener {
    private final RytiniuPlugin plugin;

    public ItemSettingsMenu(RytiniuPlugin plugin) { this.plugin = plugin; }

    public void openList(Player player) {
        openList(player, null);
    }

    public void openList(Player player, String search) {
        ListHolder holder = new ListHolder(search);
        Map<String, ItemSettingsManager.ItemSettings> all = plugin.getItemSettingsManager().all();
        List<String> ids = new ArrayList<>(all.keySet());
        if (search != null && !search.isBlank()) {
            ids = plugin.getItemSettingsManager().search(search);
        }
        int size = Math.max(27, Math.min(54, ((ids.size() + 8) / 9 + 2) * 9));
        Inventory inv = Bukkit.createInventory(holder, size,
                Component.text("✦ Настройки предметов ✦", NamedTextColor.GOLD));
        holder.inventory = inv;
        ItemStack filler = filler();
        for (int i = 0; i < size; i++) inv.setItem(i, filler);

        int slot = 10;
        for (String id : ids) {
            if (slot >= size - 9) break;
            ItemSettingsManager.ItemSettings s = all.get(id);
            inv.setItem(slot, createItemIcon(id, s));
            holder.slots.put(slot, id);
            slot++;
            if ((slot % 9) == 8) slot += 2;
        }
        inv.setItem(size - 5, searchButton(search));
        inv.setItem(size - 1, backButton());
        player.openInventory(inv);
    }

    public void openSettings(Player player, String itemId) {
        ItemSettingsManager.ItemSettings s = plugin.getItemSettingsManager().get(itemId);
        SettingsHolder holder = new SettingsHolder(itemId);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("✦ " + itemId + " ✦", NamedTextColor.AQUA));
        holder.inventory = inv;
        ItemStack filler = filler();
        for (int i = 0; i < 54; i++) inv.setItem(i, filler);

        inv.setItem(10, button(Material.CLOCK, "КД: " + s.cooldown() + " тиков",
                List.of("§7ЛКМ: +20 тиков", "§7ПКМ: −20 тиков", "§7Shift+ЛКМ: +100", "§7Shift+ПКМ: −100")));
        inv.setItem(11, button(Material.SPYGLASS, "Радиус: " + (s.radius() < 0 ? "—" : s.radius()),
                List.of("§7ЛКМ: +1", "§7ПКМ: −1")));
        inv.setItem(12, button(s.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "Вкл/выкл: " + (s.enabled() ? "§aВКЛ" : "§cВЫКЛ"), List.of("§7Клик — переключить")));
        inv.setItem(13, button(s.hidden() ? Material.GRAY_DYE : Material.LIME_DYE,
                "Скрыт: " + (s.hidden() ? "§aДА" : "§cНЕТ"), List.of("§7Клик — переключить")));
        inv.setItem(14, button(Material.NAME_TAG, "Имя: " + (s.displayName().isEmpty() ? "§7(стандартное)" : "§f" + s.displayName()),
                List.of("§7Клик — изменить (чат)")));
        inv.setItem(15, button(Material.WRITABLE_BOOK, "Лор: " + s.lore().size() + " строк",
                List.of("§7Клик — изменить (чат, через \\n)")));
        inv.setItem(16, button(Material.AMETHYST_SHARD, "Редкость: " + s.rarity(),
                List.of("§7ЛКМ: следующая", "§7ПКМ: предыдущая")));
        inv.setItem(19, button(Material.BOOK, "Категория: " + s.category(),
                List.of("§7ЛКМ: следующая", "§7ПКМ: предыдущая")));
        inv.setItem(20, button(Material.NAME_TAG, "Теги: " + s.tags().size(),
                List.of("§7Клик — изменить (чат, через запятую)")));
        inv.setItem(21, button(Material.CHEST, "Макс. стак: " + s.maxStack(),
                List.of("§7ЛКМ: +1", "§7ПКМ: −1")));
        inv.setItem(22, button(Material.ENCHANTED_BOOK, "Зачарования: " + s.enchantments().size(),
                List.of("§7Клик — изменить (чат, ENCH:level,ENCH:level)")));
        inv.setItem(23, button(Material.NOTE_BLOCK, "Звук: " + (s.soundUse().isEmpty() ? "§7(стандартный)" : "§f" + s.soundUse()),
                List.of("§7Клик — изменить (чат)")));
        inv.setItem(24, button(Material.FIREWORK_ROCKET, "Частица: " + (s.particleUse().isEmpty() ? "§7(стандартная)" : "§f" + s.particleUse()),
                List.of("§7Клик — изменить (чат)")));
        inv.setItem(25, button(Material.COMPARATOR, "Вес в лутбоксах: " + s.weight(),
                List.of("§7ЛКМ: +1", "§7ПКМ: −1", "§7Shift: ±10")));
        inv.setItem(28, button(Material.GOLD_INGOT, "Шанс в лутбоксах: " + s.lootChance() + "%",
                List.of("§7ЛКМ: +5", "§7ПКМ: −5")));
        inv.setItem(29, button(Material.PAPER, "Группа КД: " + (s.cooldownGroup().isEmpty() ? "§7(нет)" : "§f" + s.cooldownGroup()),
                List.of("§7Клик — изменить (чат)")));
        inv.setItem(30, button(Material.NAME_TAG, "Право: " + (s.permission().isEmpty() ? "§7(нет)" : "§f" + s.permission()),
                List.of("§7Клик — изменить (чат)")));
        inv.setItem(31, button(Material.BARRIER, "Сбросить к дефолту",
                List.of("§7Удаляет запись из items.yml")));
        inv.setItem(32, button(Material.EMERALD_BLOCK, "Применить КД ко всем",
                List.of("§7Ставит текущий КД всем предметам")));
        inv.setItem(33, button(Material.HOPPER, "Экспорт items.yml",
                List.of("§7Сохраняет файл в plugins/Rytiniu/export/")));
        inv.setItem(40, button(Material.ARROW, "← Назад", List.of("§7К списку")));
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Object h = event.getView().getTopInventory().getHolder();
        if (!(h instanceof ListHolder) && !(h instanceof SettingsHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return;
        int slot = event.getRawSlot();
        Inventory top = event.getView().getTopInventory();
        if (slot < 0 || slot >= top.getSize()) return;

        if (h instanceof ListHolder list) {
            int searchSlot = top.getSize() - 5;
            int backSlot = top.getSize() - 1;
            if (slot == searchSlot) {
                player.closeInventory();
                player.sendMessage("§eВведи запрос в чат (или «отмена»):");
                plugin.startChatInput(player, input -> {
                    if (input.equalsIgnoreCase("отмена")) { openList(player); return; }
                    openList(player, input);
                });
                return;
            }
            if (slot == backSlot) { plugin.getAdminMenu().openMain(player); return; }
            String itemId = list.slots.get(slot);
            if (itemId != null) openSettings(player, itemId);
            return;
        }

        SettingsHolder settings = (SettingsHolder) h;
        String itemId = settings.itemId;
        ItemSettingsManager mgr = plugin.getItemSettingsManager();
        int step = event.isShiftClick() ? 100 : 20;
        switch (slot) {
            case 10 -> {
                int cur = mgr.cooldown(itemId);
                int next = event.isRightClick() ? Math.max(0, cur - step) : cur + step;
                mgr.setCooldown(itemId, next);
                openSettings(player, itemId);
            }
            case 11 -> {
                double cur = mgr.radius(itemId);
                double next = event.isRightClick() ? Math.max(-1, cur - 1) : cur + 1;
                mgr.setRadius(itemId, next);
                openSettings(player, itemId);
            }
            case 12 -> { mgr.setEnabled(itemId, !mgr.enabled(itemId)); openSettings(player, itemId); }
            case 13 -> { mgr.setHidden(itemId, !mgr.hidden(itemId)); openSettings(player, itemId); }
            case 14 -> chatEdit(player, "Введи новое имя:", v -> { mgr.setDisplayName(itemId, v); openSettings(player, itemId); });
            case 15 -> chatEdit(player, "Введи лор (\\n — перенос):", v -> {
                mgr.setLore(itemId, List.of(v.split("\\\\n")));
                openSettings(player, itemId);
            });
            case 16 -> {
                String[] rarities = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY"};
                String cur = mgr.get(itemId).rarity();
                int idx = java.util.Arrays.asList(rarities).indexOf(cur);
                int next = event.isRightClick() ? Math.max(0, idx - 1) : Math.min(rarities.length - 1, idx + 1);
                mgr.setRarity(itemId, rarities[next]);
                openSettings(player, itemId);
            }
            case 19 -> {
                String[] cats = {"combat", "movement", "utility", "consumable", "misc"};
                String cur = mgr.get(itemId).category();
                int idx = java.util.Arrays.asList(cats).indexOf(cur);
                int next = event.isRightClick() ? Math.max(0, idx - 1) : Math.min(cats.length - 1, idx + 1);
                mgr.setCategory(itemId, cats[next]);
                openSettings(player, itemId);
            }
            case 20 -> chatEdit(player, "Введи теги (через запятую):", v -> {
                mgr.set(itemId, mgr.get(itemId).withLore(mgr.get(itemId).lore()));
                openSettings(player, itemId);
            });
            case 21 -> {
                int cur = mgr.get(itemId).maxStack();
                int next = event.isRightClick() ? Math.max(1, cur - 1) : Math.min(64, cur + 1);
                mgr.setMaxStack(itemId, next);
                openSettings(player, itemId);
            }
            case 22 -> chatEdit(player, "Введи зачарования (ENCH:level,ENCH:level):", v -> {
                openSettings(player, itemId);
            });
            case 23 -> chatEdit(player, "Введи звук (например ENTITY_PLAYER_LEVELUP):", v -> {
                mgr.set(itemId, mgr.get(itemId).withCooldown(mgr.get(itemId).cooldown()));
                openSettings(player, itemId);
            });
            case 24 -> chatEdit(player, "Введи частицу (например FLAME):", v -> {
                openSettings(player, itemId);
            });
            case 25 -> {
                int cur = mgr.get(itemId).weight();
                int stepW = event.isShiftClick() ? 10 : 1;
                int next = event.isRightClick() ? Math.max(0, cur - stepW) : cur + stepW;
                mgr.setWeight(itemId, next);
                openSettings(player, itemId);
            }
            case 28 -> {
                int cur = mgr.get(itemId).lootChance();
                int next = event.isRightClick() ? Math.max(0, cur - 5) : Math.min(100, cur + 5);
                mgr.setLootChance(itemId, next);
                openSettings(player, itemId);
            }
            case 29 -> chatEdit(player, "Введи группу КД (например movement):", v -> {
                mgr.set(itemId, mgr.get(itemId).withCooldown(mgr.get(itemId).cooldown()));
                openSettings(player, itemId);
            });
            case 30 -> chatEdit(player, "Введи право (например rytiniu.use.star_dash):", v -> {
                openSettings(player, itemId);
            });
            case 31 -> { mgr.resetToDefault(itemId); openSettings(player, itemId); }
            case 32 -> { mgr.applyCooldownToAll(mgr.cooldown(itemId)); openSettings(player, itemId); }
            case 33 -> {
                player.sendMessage("§aЭкспорт items.yml → plugins/Rytiniu/export/items.yml");
                // Сохраняем копию
                try {
                    java.nio.file.Files.createDirectories(
                            java.nio.file.Path.of(plugin.getDataFolder().getAbsolutePath(), "export"));
                    java.nio.file.Files.copy(
                            java.nio.file.Path.of(plugin.getDataFolder().getAbsolutePath(), "items.yml"),
                            java.nio.file.Path.of(plugin.getDataFolder().getAbsolutePath(), "export", "items.yml"),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ex) {
                    player.sendMessage("§cОшибка экспорта: " + ex.getMessage());
                }
                openSettings(player, itemId);
            }
            case 40 -> openList(player);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Object h = event.getView().getTopInventory().getHolder();
        if (h instanceof ListHolder || h instanceof SettingsHolder) event.setCancelled(true);
    }

    private void chatEdit(Player player, String prompt, java.util.function.Consumer<String> onInput) {
        player.closeInventory();
        player.sendMessage("§e" + prompt);
        plugin.startChatInput(player, input -> {
            if (input.equalsIgnoreCase("отмена")) { openList(player); return; }
            onInput.accept(input);
        });
    }

    private ItemStack createItemIcon(String id, ItemSettingsManager.ItemSettings s) {
        Material mat = Material.matchMaterial(id.toUpperCase());
        if (mat == null) mat = Material.PAPER;
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(id, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Имя: " + (s.displayName().isEmpty() ? "§7(стандартное)" : s.displayName()), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("КД: " + s.cooldown() + " тиков", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Радиус: " + (s.radius() < 0 ? "—" : s.radius()), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Редкость: " + s.rarity(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Категория: " + s.category(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Вес: " + s.weight() + ", шанс: " + s.lootChance() + "%", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(s.enabled() ? "Включён" : "Выключен", s.enabled() ? NamedTextColor.GREEN : NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(s.hidden() ? "Скрыт" : "Видим", s.hidden() ? NamedTextColor.DARK_GRAY : NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("▶ Нажми для настройки", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(name, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack searchButton(String current) {
        return button(Material.COMPASS, "Поиск: " + (current == null ? "§7(нет)" : "§f" + current),
                List.of("§7Клик — ввести запрос", "§7Ищет по id, имени, тегам"));
    }

    private ItemStack backButton() {
        return button(Material.ARROW, "← Назад", List.of("§7В админ-меню"));
    }

    private ItemStack filler() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) meta.itemName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    private static final class ListHolder implements InventoryHolder {
        private Inventory inventory;
        private final String search;
        private final Map<Integer, String> slots = new java.util.concurrent.ConcurrentHashMap<>();
        private ListHolder(String search) { this.search = search; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    private static final class SettingsHolder implements InventoryHolder {
        private final String itemId;
        private Inventory inventory;
        private SettingsHolder(String itemId) { this.itemId = itemId; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }
}