package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

/**
 * Ключи к лутбоксам.
 * <p>Ключ — предмет с PDC {@code rytiniu:key} = boxId и {@code rytiniu:key_rarity} = ItemRarity.
 * ПКМ по ключу открывает меню выбора лутбокса. При открытии лутбокса (если
 * {@code loot.require-key.<box>: true}) ключ списывается.</p>
 */
public final class KeyManager implements Listener {
    public static final NamespacedKey KEY_KEY = new NamespacedKey("rytiniu", "key");
    public static final NamespacedKey KEY_RARITY_KEY = new NamespacedKey("rytiniu", "key_rarity");

    private final RytiniuPlugin plugin;

    KeyManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    // --- Создание ключа ---

    public ItemStack createKey(String boxId, ItemRarity rarity) {
        Material material = switch (rarity) {
            case COMMON -> Material.TRIPWIRE_HOOK;
            case UNCOMMON -> Material.GOLD_NUGGET;
            case RARE -> Material.AMETHYST_SHARD;
            case EPIC -> Material.ECHO_SHARD;
            case LEGENDARY -> Material.NETHER_STAR;
        };
        ItemStack key = new ItemStack(material);
        ItemMeta meta = key.getItemMeta();
        if (meta == null) return key;
        String boxName = plugin.getLootManager().boxNamePublic(boxId);
        meta.itemName(Component.text("Ключ: " + boxName, rarity.color())
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Лутбокс: " + boxName, NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Редкость: " + rarity.displayName(), rarity.color())
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("ПКМ — открыть меню лутбоксов", NamedTextColor.YELLOW)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(KEY_KEY, PersistentDataType.STRING, boxId);
        meta.getPersistentDataContainer().set(KEY_RARITY_KEY, PersistentDataType.STRING, rarity.name());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        key.setItemMeta(meta);
        return key;
    }

    // --- Проверки ---

    public String keyBoxId(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(KEY_KEY, PersistentDataType.STRING);
    }

    public ItemRarity keyRarity(ItemStack item) {
        if (item == null || item.getType().isAir()) return ItemRarity.COMMON;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return ItemRarity.COMMON;
        String raw = meta.getPersistentDataContainer().get(KEY_RARITY_KEY, PersistentDataType.STRING);
        return raw == null ? ItemRarity.COMMON : ItemRarity.fromId(raw);
    }

    /** Сколько ключей к этому лутбоксу есть у игрока (во всём инвентаре). */
    public int countKeys(Player player, String boxId) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || item.getType().isAir()) continue;
            if (boxId.equals(keyBoxId(item))) count += item.getAmount();
        }
        return count;
    }

    /** Есть ли у игрока хотя бы один ключ к этому лутбоксу. */
    public boolean hasKey(Player player, String boxId) {
        return countKeys(player, boxId) > 0;
    }

    /** Списывает один ключ к указанному лутбоксу. */
    public boolean consumeKey(Player player, String boxId) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType().isAir()) continue;
            if (!boxId.equals(keyBoxId(stack))) continue;
            if (stack.getAmount() > 1) {
                stack.setAmount(stack.getAmount() - 1);
            } else {
                player.getInventory().setItem(i, new ItemStack(Material.AIR));
            }
            return true;
        }
        return false;
    }

    /** Выдаёт ключ в инвентарь (с дропом при переполнении). */
    public void giveKey(Player player, String boxId, ItemRarity rarity) {
        ItemStack key = createKey(boxId, rarity);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(key);
        overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
        player.sendMessage("§aПолучен ключ: §f" + plugin.getLootManager().boxNamePublic(boxId)
                + " §7(" + rarity.color() + rarity.displayName() + "§7)");
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.2f);
    }

    // --- ПКМ по ключу → меню ---

    @EventHandler
    public void onKeyUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null) return;
        String boxId = keyBoxId(item);
        if (boxId == null) return;
        event.setCancelled(true);
        openLootboxMenu(event.getPlayer());
    }

    // --- Меню выбора лутбокса ---

    public void openLootboxMenu(Player player) {
        List<String> boxIds = plugin.getLootManager().knownBoxIds();
        LootboxKeyHolder holder = new LootboxKeyHolder();
        int size = Math.max(27, Math.min(54, ((boxIds.size() + 8) / 9 + 2) * 9));
        Inventory inv = Bukkit.createInventory(holder, size,
                Component.text("✦ Лутбоксы (ключи) ✦", NamedTextColor.GOLD));
        holder.inventory = inv;

        ItemStack filler = filler();
        for (int i = 0; i < size; i++) inv.setItem(i, filler);

        int slot = 10;
        for (String boxId : boxIds) {
            if (slot >= size - 9) break;
            int keys = countKeys(player, boxId);
            boolean requireKey = plugin.getLootManager().requiresKey(boxId);
            inv.setItem(slot, createMenuIcon(boxId, keys, requireKey));
            holder.boxSlots.put(slot, boxId);
            slot++;
            if ((slot % 9) == 8) slot += 2;
        }
        inv.setItem(size - 1, backButton());
        player.openInventory(inv);
    }

    private ItemStack createMenuIcon(String boxId, int keys, boolean requireKey) {
        Material mat = switch (boxId) {
            case "dark" -> Material.NETHER_STAR;
            case "ancient" -> Material.TOTEM_OF_UNDYING;
            default -> Material.BREEZE_ROD;
        };
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.itemName(Component.text(plugin.getLootManager().boxNamePublic(boxId), NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Ключей у тебя: " + keys, keys > 0 ? NamedTextColor.GREEN : NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Требуется ключ: " + (requireKey ? "да" : "нет"), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("▶ Нажми, чтобы открыть", NamedTextColor.YELLOW)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack filler() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) meta.itemName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack backButton() {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) meta.itemName(Component.text("Закрыть", NamedTextColor.YELLOW));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof LootboxKeyHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        if (slot == event.getView().getTopInventory().getSize() - 1) {
            player.closeInventory();
            return;
        }
        String boxId = holder.boxSlots.get(slot);
        if (boxId == null) return;
        player.closeInventory();
        attemptOpen(player, boxId);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof LootboxKeyHolder) {
            event.setCancelled(true);
        }
    }

    /** Открывает лутбокс, если это разрешено (ключ есть / не требуется). */
    public void attemptOpen(Player player, String boxId) {
        boolean requireKey = plugin.getLootManager().requiresKey(boxId);
        if (requireKey) {
            if (!hasKey(player, boxId)) {
                player.sendMessage("§cНужен ключ к лутбоксу «"
                        + plugin.getLootManager().boxNamePublic(boxId) + "».");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            if (!consumeKey(player, boxId)) {
                player.sendMessage("§cНе удалось списать ключ.");
                return;
            }
            player.sendMessage("§aКлюч использован.");
        }
        plugin.getLootManager().openBoxFromCommand(player, boxId);
    }

    private static final class LootboxKeyHolder implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, String> boxSlots = new ConcurrentHashMap<>();
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }
}