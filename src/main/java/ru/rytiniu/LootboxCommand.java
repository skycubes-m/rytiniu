package ru.rytiniu;

import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * /lootbox — открывает меню выбора лутбокса (только те, на которые есть ключ
 * или которые не требуют ключ).
 */
public final class LootboxCommand implements TabExecutor {
    private final RytiniuPlugin plugin;

    public LootboxCommand(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cКоманда доступна только в игре.");
            return true;
        }
        if (!player.hasPermission("rytiniu.lootbox") && !player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            player.sendMessage("§cНет прав.");
            return true;
        }
        plugin.getKeyManager().openLootboxMenu(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }
}