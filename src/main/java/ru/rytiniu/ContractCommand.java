package ru.rytiniu;

import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class ContractCommand implements TabExecutor {
    private final RytiniuPlugin plugin;
    public ContractCommand(RytiniuPlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cКоманда доступна только в игре.");
            return true;
        }
        if (!player.hasPermission("rytiniu.contract") && !player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            player.sendMessage("§cНет прав.");
            return true;
        }
        plugin.getContractManager().open(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }
}