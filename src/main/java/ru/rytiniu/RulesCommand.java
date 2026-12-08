package ru.rytiniu;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class RulesCommand implements TabExecutor {
    private final RytiniuPlugin plugin;

    public RulesCommand(RytiniuPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        List<String> rules = plugin.getConfig().getStringList("rules.lines");
        String title = plugin.getConfig().getString("rules.title", "§6✦ Правила сервера ✦");

        if (rules.isEmpty()) {
            sender.sendMessage("§cПравила не настроены. Добавьте rules.lines в config.yml.");
            return true;
        }

        if (sender instanceof Player player) {
            // Отправляем в чат (в Adventure), чтобы цвета работали.
            player.sendMessage(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                    .legacySection().deserialize(title.replace('&', '§')));
            for (String line : rules) {
                player.sendMessage(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                        .legacySection().deserialize(line.replace('&', '§')));
            }
        } else {
            sender.sendMessage(title.replace('&', '§'));
            for (String line : rules) sender.sendMessage(line.replace('&', '§'));
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }
}