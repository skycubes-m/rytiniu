package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class ProfileCommand implements TabExecutor {
    private final RytiniuPlugin plugin;

    public ProfileCommand(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cКоманда доступна только в игре.");
            return true;
        }
        if (!player.hasPermission("rytiniu.profile")
                && !player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            player.sendMessage("§cНет прав на просмотр профиля.");
            return true;
        }

        Player target;
        if (args.length >= 1) {
            if (!player.hasPermission("rytiniu.profile.others")
                    && !player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
                player.sendMessage("§cТы можешь смотреть только свой профиль.");
                return true;
            }
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                player.sendMessage("§cИгрок не найден в сети.");
                return true;
            }
        } else {
            target = player;
        }
        plugin.getProfileMenu().open(player, target);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1
                && (sender.hasPermission("rytiniu.profile.others")
                    || sender.hasPermission(RytiniuPlugin.ADMIN_PERMISSION))) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(player.getName());
            }
            return out;
        }
        return List.of();
    }
}