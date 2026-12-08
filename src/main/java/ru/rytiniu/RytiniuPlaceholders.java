package ru.rytiniu;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class RytiniuPlaceholders extends PlaceholderExpansion {
    private final RytiniuPlugin plugin;

    public RytiniuPlaceholders(RytiniuPlugin plugin) { this.plugin = plugin; }

    @Override public String getIdentifier() { return "rytiniu"; }
    @Override public String getAuthor() { return "Rytiniu"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) return "";
        Player online = player.getPlayer();
        String lower = params.toLowerCase();

        if (lower.startsWith("cooldown_")) {
            if (online == null) return "0";
            String itemId = params.substring("cooldown_".length());
            return String.valueOf(plugin.getCooldownManager().remainingMillis(online, itemId) / 1000L);
        }
        if (lower.equals("links")) {
            return String.valueOf(plugin.getFateLinkManager().activeLinks().size());
        }
        if (lower.equals("loot_opened")) {
            return String.valueOf(plugin.getConfig().getInt("loot.opened." + player.getUniqueId()));
        }
        if (lower.equals("rank")) {
            if (online != null && online.hasPermission("rytiniu.kit.donate")) return "Donate";
            if (online != null && online.hasPermission("rytiniu.admin")) return "Admin";
            return "Player";
        }
        if (lower.equals("balance") || lower.equals("balance_formatted")) {
            return plugin.getEconomyHook() == null ? "0" : plugin.getEconomyHook().balanceString(player.getUniqueId(), lower.endsWith("_formatted"));
        }
        return null;
    }
}