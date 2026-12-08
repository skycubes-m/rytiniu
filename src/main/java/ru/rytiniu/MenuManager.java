package ru.rytiniu;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.io.IOException;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class MenuManager implements Listener, TabExecutor {
    private static final int EDITOR_SAVE_SLOT = 49;
    private static final Material BORDER_MATERIAL = Material.BLACK_STAINED_GLASS_PANE;
    private static final Material FILL_MATERIAL = Material.GRAY_STAINED_GLASS_PANE;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final RytiniuPlugin plugin;
    private final File menuFile;
    private final Map<UUID, EditSession> chatEdits = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> moveSelections = new ConcurrentHashMap<>();
    private volatile MenuData data;

    MenuManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.menuFile = new File(plugin.getDataFolder(), "menu.yml");
        if (!menuFile.exists()) plugin.saveResource("menu.yml", false);
        try {
            data = readMenu();
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("Could not load menu.yml", exception);
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) open(player);
            else sender.sendMessage("Используйте /menu в игре.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("edit")) {
            if (!requireAdmin(sender)) return true;
            if (sender instanceof Player player) openEditor(player);
            else sender.sendMessage("Редактор меню доступен только в игре.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!requireAdmin(sender)) return true;
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                try {
                    MenuData loaded = readMenu();
                    data = loaded;
                    send(sender, "§aМеню перезагружено.");
                } catch (IOException | InvalidConfigurationException exception) {
                    plugin.getLogger().severe("Could not reload menu.yml: " + exception.getMessage());
                    send(sender, "§cНе удалось перезагрузить menu.yml. Подробности в консоли.");
                }
            });
            return true;
        }
        sender.sendMessage("§e/menu [edit|reload]");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                 @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1 || !sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return List.of("edit", "reload").stream().filter(option -> option.startsWith(prefix)).toList();
    }

    public void open(Player player) {
        player.getScheduler().run(plugin, task -> openMenuNow(player), () -> {});
    }

    private void openMenuNow(Player player) {
        MenuData snapshot = data;
        MenuHolder holder = new MenuHolder(snapshot.size(), legacy(snapshot.title()));
        Inventory inventory = holder.getInventory();
        renderItems(inventory, snapshot);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 1.0f, 1.0f);
    }

    private void openEditor(Player player) {
        player.getScheduler().run(plugin, task -> openEditorNow(player), () -> {});
    }

    private void openEditorNow(Player player) {
        moveSelections.remove(player.getUniqueId());
        MenuData snapshot = data;
        MenuEditorHolder holder = new MenuEditorHolder(legacy(snapshot.title() + " | Редактор"));
        Inventory inventory = holder.getInventory();
        renderItems(inventory, snapshot);
        inventory.setItem(EDITOR_SAVE_SLOT, namedItem(Material.EMERALD, "§aСохранить",
                List.of("§7Записать menu.yml")));
        player.openInventory(inventory);
    }

    private void renderItems(Inventory inventory, MenuData snapshot) {
        if (snapshot.fillEmpty()) {
            ItemStack border = namedItem(BORDER_MATERIAL, " ", List.of());
            ItemStack fill = namedItem(FILL_MATERIAL, " ", List.of());
            int size = inventory.getSize();
            for (int slot = 0; slot < size; slot++) {
                boolean isBorder = slot < 9 || slot >= size - 9 || slot % 9 == 0 || slot % 9 == 8;
                inventory.setItem(slot, isBorder ? border : fill);
            }
        }
        for (Map.Entry<Integer, MenuButton> entry : snapshot.items().entrySet()) {
            if (entry.getKey() < inventory.getSize()) {
                inventory.setItem(entry.getKey(), createButtonItem(entry.getValue()));
            }
        }
    }

    private ItemStack createButtonItem(MenuButton button) {
        ItemStack item = new ItemStack(button.material());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(legacy(button.name()));
            List<Component> lore = new ArrayList<>();
            for (String line : button.lore().split("\n", -1)) lore.add(legacy(line));
            if (!lore.isEmpty()) meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack namedItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(legacy(name));
            if (!lore.isEmpty()) meta.lore(lore.stream().map(MenuManager::legacy).toList());
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        Object holder = top.getHolder();
        if (!(holder instanceof MenuHolder) && !(holder instanceof MenuEditorHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) return;

        if (holder instanceof MenuEditorHolder) {
            if (!player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return;
            player.getScheduler().run(plugin, task -> handleEditorClick(player, slot, event.isShiftClick(),
                    event.getClick().isRightClick(), event.getClick().isLeftClick()), () -> {});
        } else {
            player.getScheduler().run(plugin, task -> handleMenuClick(player, slot), () -> {});
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        Object holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof MenuHolder || holder instanceof MenuEditorHolder) event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof MenuEditorHolder
                && event.getPlayer() instanceof Player player) {
            player.getScheduler().run(plugin, task -> {
                if (moveSelections.remove(player.getUniqueId()) != null) player.setItemOnCursor(null);
            }, () -> moveSelections.remove(player.getUniqueId()));
        }
    }

    private void handleMenuClick(Player player, int slot) {
        MenuButton button = data.items().get(slot);
        if (button == null) return;
        if (!button.permission().isEmpty() && !player.hasPermission(button.permission())) {
            player.sendMessage("§cУ вас нет доступа");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
        String command = replacePlaceholders(button.command(), player);
        if (button.closeOnClick()) player.closeInventory();
        
        // Обработка tellraw (для ссылок) — выполняем от консоли
        if (command.toLowerCase().startsWith("tellraw ")) {
            Bukkit.getGlobalRegionScheduler().run(plugin,
                    task -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
            return;
        }
        
        if (button.executeAsConsole()) {
            Bukkit.getGlobalRegionScheduler().run(plugin,
                    task -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
        } else {
            player.performCommand(command);
        }
    }

    private void handleEditorClick(Player player, int slot, boolean shift, boolean right, boolean left) {
        if (slot == EDITOR_SAVE_SLOT) {
            if (left || right) save(player);
            return;
        }
        if (slot >= data.size()) return;
        MenuButton button = data.items().get(slot);
        if (shift && left && button != null) {
            updateButton(slot, null);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            openEditorNow(player);
            return;
        }
        if (right) {
            moveButton(player, slot);
            return;
        }
        if (left) {
            if (button == null) {
                beginChatEdit(player, slot, null);
            } else {
                beginChatEdit(player, slot, button);
            }
        }
    }

    private void moveButton(Player player, int slot) {
        UUID playerId = player.getUniqueId();
        Integer source = moveSelections.remove(playerId);
        if (source == null) {
            if (data.items().containsKey(slot)) {
                if (!player.getItemOnCursor().isEmpty()) {
                    player.sendMessage("§cОсвободите курсор перед перемещением кнопки.");
                    return;
                }
                moveSelections.put(playerId, slot);
                player.setItemOnCursor(createButtonItem(data.items().get(slot)));
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            }
            return;
        }
        player.setItemOnCursor(null);
        if (source == slot) return;
        synchronized (this) {
            Map<Integer, MenuButton> items = new HashMap<>(data.items());
            MenuButton selected = items.remove(source);
            MenuButton displaced = items.remove(slot);
            if (displaced != null) items.put(source, displaced);
            if (selected != null) items.put(slot, selected);
            data = data.withItems(items);
        }
        save(null);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
        openEditorNow(player);
    }

    private void beginChatEdit(Player player, int slot, @Nullable MenuButton existing) {
        EditSession session = new EditSession(slot, existing);
        chatEdits.put(player.getUniqueId(), session);
        player.closeInventory();
        player.sendMessage("§eВведите материал кнопки (например, DIAMOND). Напишите «отмена» для отмены.");
    }

    @EventHandler
    public void onChatEdit(AsyncChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!chatEdits.containsKey(playerId)) return;
        event.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        Player player = event.getPlayer();
        player.getScheduler().run(plugin, task -> acceptChatInput(player, message), () -> chatEdits.remove(playerId));
    }

    private void acceptChatInput(Player player, String input) {
        UUID playerId = player.getUniqueId();
        EditSession session = chatEdits.get(playerId);
        if (session == null) return;
        if (input.equalsIgnoreCase("отмена")) {
            chatEdits.remove(playerId);
            player.sendMessage("§7Редактирование отменено.");
            openEditorNow(player);
            return;
        }

        switch (session.step) {
            case 0 -> {
                Material material = Material.matchMaterial(input.trim());
                if (material == null || !material.isItem() || material.isAir()) {
                    player.sendMessage("§cНеизвестный предмет. Введите корректный Material.");
                    return;
                }
                session.material = material;
                session.step++;
                player.sendMessage("§eВведите название кнопки (цвета через &).");
            }
            case 1 -> {
                if (input.isBlank()) {
                    player.sendMessage("§cНазвание не может быть пустым.");
                    return;
                }
                session.name = input;
                session.step++;
                player.sendMessage("§eВведите описание; переносы строк задаются через \\n. Пусто — без описания.");
            }
            case 2 -> {
                session.lore = input.replace("\\n", "\n");
                session.step++;
                player.sendMessage("§eВведите команду без /.");
            }
            case 3 -> {
                String command = input.trim();
                while (command.startsWith("/")) command = command.substring(1);
                if (command.isBlank()) {
                    player.sendMessage("§cКоманда не может быть пустой.");
                    return;
                }
                session.command = command;
                session.step++;
                player.sendMessage("§eВведите право доступа или оставьте поле пустым.");
            }
            case 4 -> {
                session.permission = input.trim();
                MenuButton updated = new MenuButton(session.material, session.name, session.lore,
                        session.command, session.permission, session.executeAsConsole, session.closeOnClick);
                updateButton(session.slot, updated);
                chatEdits.remove(playerId);
                player.sendMessage("§aКнопка настроена.");
                openEditorNow(player);
                save(null);
            }
            default -> throw new IllegalStateException("Unexpected menu edit step: " + session.step);
        }
    }

    private void save(@Nullable Player notifyPlayer) {
        MenuData snapshot = data;
        plugin.getAsyncConfigSaver().saveYamlAsync(menuFile, serializeMenu(snapshot));
        if (notifyPlayer != null) send(notifyPlayer, "§aМеню сохранено.");
    }

    private void updateButton(int slot, @Nullable MenuButton button) {
        synchronized (this) {
            Map<Integer, MenuButton> items = new HashMap<>(data.items());
            if (button == null) items.remove(slot);
            else items.put(slot, button);
            data = data.withItems(items);
        }
    }

    private MenuData readMenu() throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(menuFile);
        ConfigurationSection section = yaml.getConfigurationSection("menu");
        String title = section == null ? "&3✦ Меню Сервера ✦"
                : section.getString("title", "&3✦ Меню Сервера ✦");
        int size = section == null ? 54 : section.getInt("size", 54);
        if (size < 9 || size > 54 || size % 9 != 0) {
            plugin.getLogger().warning("Invalid menu.size in menu.yml; using 54.");
            size = 54;
        }
        boolean fillEmpty = section == null || section.getBoolean("fill-empty", true);
        Map<Integer, MenuButton> items = new HashMap<>();
        ConfigurationSection configuredItems = section == null ? null : section.getConfigurationSection("items");
        if (configuredItems != null) {
            for (String key : configuredItems.getKeys(false)) {
                int slot;
                try {
                    slot = Integer.parseInt(key);
                } catch (NumberFormatException exception) {
                    plugin.getLogger().warning("Ignoring invalid menu item slot: " + key);
                    continue;
                }
                ConfigurationSection item = configuredItems.getConfigurationSection(key);
                if (item == null || slot < 0 || slot >= size) {
                    plugin.getLogger().warning("Ignoring invalid menu item at slot " + key);
                    continue;
                }
                if (slot == EDITOR_SAVE_SLOT) {
                    plugin.getLogger().warning("Ignoring menu item in reserved editor save slot 49.");
                    continue;
                }
                Material material = Material.matchMaterial(item.getString("material", ""));
                String command = item.getString("command", "").trim();
                if (material == null || !material.isItem() || material.isAir() || command.isEmpty()) {
                    plugin.getLogger().warning("Ignoring invalid menu item at slot " + key);
                    continue;
                }
                items.put(slot, new MenuButton(material, item.getString("name", material.name()),
                        item.getString("lore", ""), command, item.getString("permission", ""),
                        item.getString("execute-as", "player").equalsIgnoreCase("console"),
                        item.getBoolean("close-on-click", true)));
            }
        }
        return new MenuData(title, size, fillEmpty, items);
    }

    private YamlConfiguration serializeMenu(MenuData snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("menu.title", snapshot.title());
        yaml.set("menu.size", snapshot.size());
        yaml.set("menu.fill-empty", snapshot.fillEmpty());
        if (snapshot.items().isEmpty()) yaml.set("menu.items", Map.of());
        for (Map.Entry<Integer, MenuButton> entry : snapshot.items().entrySet()) {
            String path = "menu.items." + entry.getKey() + ".";
            MenuButton button = entry.getValue();
            yaml.set(path + "material", button.material().name());
            yaml.set(path + "name", button.name());
            yaml.set(path + "lore", button.lore());
            yaml.set(path + "command", button.command());
            yaml.set(path + "permission", button.permission());
            yaml.set(path + "execute-as", button.executeAsConsole() ? "console" : "player");
            yaml.set(path + "close-on-click", button.closeOnClick());
        }
        return yaml;
    }

    private String replacePlaceholders(String command, Player player) {
        var location = player.getLocation();
        return command.replace("%player%", player.getName())
                .replace("%world%", location.getWorld().getName())
                .replace("%x%", String.valueOf(location.getBlockX()))
                .replace("%y%", String.valueOf(location.getBlockY()))
                .replace("%z%", String.valueOf(location.getBlockZ()));
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return true;
        sender.sendMessage("§cНет прав.");
        return false;
    }

    private void send(CommandSender sender, String message) {
        if (sender instanceof Player player) {
            player.getScheduler().run(plugin, task -> player.sendMessage(message), () -> {});
        } else {
            sender.sendMessage(message);
        }
    }

    private static Component legacy(String text) {
        return LEGACY.deserialize(text.replace('&', '§'));
    }

    private record MenuData(String title, int size, boolean fillEmpty, Map<Integer, MenuButton> items) {
        MenuData {
            items = Map.copyOf(items);
        }

        MenuData withItems(Map<Integer, MenuButton> items) {
            return new MenuData(title, size, fillEmpty, items);
        }
    }

    private record MenuButton(Material material, String name, String lore, String command, String permission,
                              boolean executeAsConsole, boolean closeOnClick) {}

    private static final class EditSession {
        private final int slot;
        private int step;
        private Material material;
        private String name;
        private String lore;
        private String command;
        private String permission;
        private final boolean executeAsConsole;
        private final boolean closeOnClick;

        private EditSession(int slot, @Nullable MenuButton existing) {
            this.slot = slot;
            this.material = existing == null ? Material.STONE : existing.material();
            this.name = existing == null ? "" : existing.name();
            this.lore = existing == null ? "" : existing.lore();
            this.command = existing == null ? "" : existing.command();
            this.permission = existing == null ? "" : existing.permission();
            this.executeAsConsole = existing != null && existing.executeAsConsole();
            this.closeOnClick = existing == null || existing.closeOnClick();
        }
    }
}