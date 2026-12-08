package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;

public final class ProfileMenu implements Listener {
    private final RytiniuPlugin plugin;

    public ProfileMenu(RytiniuPlugin plugin) { this.plugin = plugin; }

    public void open(Player viewer, Player target) {
        ProfileHolder holder = new ProfileHolder();
        Inventory inv = Bukkit.createInventory(holder, 45,
                Component.text("Профиль: " + target.getName(), NamedTextColor.DARK_AQUA));
        holder.inventory = inv;

        ItemStack glass = createItem(Material.CYAN_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 45; i++) inv.setItem(i, glass);

        // Голова — только имя и мир, без UUID и статистики.
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta headMeta = (SkullMeta) head.getItemMeta();
        if (headMeta != null) {
            headMeta.setOwningPlayer(target);
            headMeta.itemName(Component.text(target.getName(), NamedTextColor.AQUA)
                    .decoration(TextDecoration.ITALIC, false));
            headMeta.lore(List.of(
                    Component.text("Мир: " + target.getWorld().getName(), NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            head.setItemMeta(headMeta);
            inv.setItem(4, head);
        }

        int ticksLived = target.getStatistic(Statistic.PLAY_ONE_MINUTE);
        long totalSeconds = ticksLived / 20L;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        inv.setItem(10, createItem(Material.CLOCK, "§eВремя в игре",
                List.of("§7Всего: §f" + hours + " ч. " + minutes + " мин.")));

        inv.setItem(12, createItem(Material.IRON_SWORD, "§cУбийства игроков",
                List.of("§7Всего: §f" + target.getStatistic(Statistic.PLAYER_KILLS))));

        inv.setItem(14, createItem(Material.SKELETON_SKULL, "§4Смерти",
                List.of("§7Всего: §f" + target.getStatistic(Statistic.DEATHS))));

        inv.setItem(16, createItem(Material.DIAMOND_SWORD, "§aУбийства мобов",
                List.of("§7Всего: §f" + target.getStatistic(Statistic.MOB_KILLS))));

        int opened = plugin.getConfig().getInt("loot.opened." + target.getUniqueId());
        inv.setItem(20, createItem(Material.CHEST, "§6Лутбоксы",
                List.of("§7Открыто: §f" + opened)));

        FateLink link = plugin.getFateLinkManager().linkOf(target.getUniqueId());
        List<String> linkLore = new ArrayList<>();
        if (link == null) linkLore.add("§7Нет активной связи.");
        else {
            java.util.UUID otherId = link.other(target.getUniqueId());
            String otherName = otherId == null ? "?" : plugin.getFateLinkManager().playerName(otherId);
            long seconds = Math.max(0, (link.expiresAt - System.currentTimeMillis()) / 1000);
            linkLore.add("§7Связан с: §d" + otherName);
            linkLore.add("§7Осталось: §e" + seconds + "с");
            linkLore.add("§7Тип: §f" + (link.lasso ? "лассо" : "нить"));
        }
        inv.setItem(24, createItem(Material.LEAD, "§dСвязь", linkLore));

        long lastClaim = plugin.getConfig().getLong("newyear.last-claims." + target.getUniqueId());
        String claimInfo = lastClaim == 0 ? "§7никогда"
                : "§e" + java.time.Instant.ofEpochMilli(lastClaim)
                        .atZone(java.time.ZoneId.of("Europe/Moscow")).toLocalDate();
        inv.setItem(31, createItem(Material.SNOWBALL, "§aНовогодний подарок",
                List.of("§7Последний: " + claimInfo)));

        viewer.openInventory(inv);
    }

    private ItemStack createItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(LegacyComponentSerializer.legacySection().deserialize(name));
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(LegacyComponentSerializer.legacySection().deserialize(s));
            if (!l.isEmpty()) meta.lore(l);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ProfileHolder) {
            event.setCancelled(true);
        }
    }

    private static final class ProfileHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }
}