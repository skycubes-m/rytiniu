package ru.rytiniu;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

final class HornListener implements Listener {
    private static final NamespacedKey ALARM_KEY = key("horn_alarm");
    private static final NamespacedKey GATHER_KEY = key("horn_gather");
    private static final NamespacedKey JOURNEY_KEY = key("horn_journey");
    private final RytiniuPlugin plugin;

    HornListener(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    static ItemStack createHorn(String id, String name, NamedTextColor color, boolean forMenu) {
        ItemStack horn = new ItemStack(Material.GOAT_HORN);
        ItemMeta meta = horn.getItemMeta();
        if (meta == null) return horn;
        meta.itemName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        meta.lore(forMenu
                ? List.of(Component.text("ПКМ — сыграть звук, заданный в конфиге", NamedTextColor.GRAY)
                                .decoration(TextDecoration.ITALIC, false),
                        Component.empty(), Component.text("▶ Нажми, чтобы получить", NamedTextColor.YELLOW)
                                .decoration(TextDecoration.ITALIC, false))
                : List.of(Component.text("ПКМ — сыграть звук, заданный в конфиге", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(key("horn_" + id), PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(AdminMenu.ITEM_ID_KEY, PersistentDataType.STRING, "horn_" + id);
        horn.setItemMeta(meta);
        return horn;
    }

    @EventHandler
    public void onHornBlown(PlayerInteractEvent event) {
        plugin.getErrorLogManager().runItemAction(event.getItem(), "horn_use",
                event.getPlayer(), () -> handleHornBlown(event));
    }

    private void handleHornBlown(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) return;
        var data = item.getItemMeta().getPersistentDataContainer();
        String soundId;
        if (data.has(ALARM_KEY, PersistentDataType.BYTE)) soundId = plugin.getConfig().getString("horns.sounds.alarm");
        else if (data.has(GATHER_KEY, PersistentDataType.BYTE)) soundId = plugin.getConfig().getString("horns.sounds.gather");
        else if (data.has(JOURNEY_KEY, PersistentDataType.BYTE)) soundId = plugin.getConfig().getString("horns.sounds.journey");
        else return;

        event.setCancelled(true);
        if (soundId == null || soundId.isBlank()) {
            event.getPlayer().sendMessage("§cДля этого рога не задан звук в config.yml.");
            return;
        }
        Player player = event.getPlayer();
        player.getWorld().playSound(player.getLocation(), soundId, 1.0f, 1.0f);
    }

    private static NamespacedKey key(String value) {
        return new NamespacedKey("rytiniu", value);
    }
}
