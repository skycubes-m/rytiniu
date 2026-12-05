package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class RytiniuPlugin extends JavaPlugin {
    public static final String ADMIN_PERMISSION = "rytiniu.admin";
    private static final List<String> ALL_SUBCOMMANDS = List.of(
            "help", "reload", "cooldowns", "fate", "kits", "stats", "sound", "horn", "create", "boss", "errors"
    );

    private AdminMenu adminMenu;
    private LootManager lootManager;
    private CraftManager craftManager;
    private CooldownManager cooldownManager;
    private FateLinkManager fateLinkManager;
    private ActiveItemListener activeItemListener;
    private GravityMace gravityMace;
    private DonorKitMenu donorKitMenu;
    private ItemStatistics itemStatistics;
    private HornSoundManager hornSoundManager;
    private BossManager bossManager;
    private BossAnnouncer bossAnnouncer;
    private ErrorLogManager errorLogManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        cooldownManager = new CooldownManager();
        fateLinkManager = new FateLinkManager(this, cooldownManager);
        craftManager = new CraftManager(this);
        adminMenu = new AdminMenu(this, craftManager, cooldownManager, fateLinkManager);
        lootManager = new LootManager(this);
        donorKitMenu = new DonorKitMenu(this);
        activeItemListener = new ActiveItemListener(this);
        gravityMace = new GravityMace(this);
        itemStatistics = new ItemStatistics(this);
        hornSoundManager = new HornSoundManager(this);
        bossManager = new BossManager(this);
        bossAnnouncer = new BossAnnouncer(this);
        errorLogManager = new ErrorLogManager(this);

        getServer().getPluginManager().registerEvents(adminMenu, this);
        getServer().getPluginManager().registerEvents(gravityMace, this);
        getServer().getPluginManager().registerEvents(fateLinkManager, this);
        getServer().getPluginManager().registerEvents(new WindPowderMenu(this), this);
        getServer().getPluginManager().registerEvents(lootManager, this);
        getServer().getPluginManager().registerEvents(donorKitMenu, this);
        getServer().getPluginManager().registerEvents(new ConsumableItemListener(this), this);
        getServer().getPluginManager().registerEvents(new UtilityItemListener(this), this);
        getServer().getPluginManager().registerEvents(new HornListener(this), this);
        getServer().getPluginManager().registerEvents(activeItemListener, this);
        getServer().getPluginManager().registerEvents(activeItemListener.getWorldEffects(), this);
        getServer().getPluginManager().registerEvents(new CombatItemListener(this), this);
        getServer().getPluginManager().registerEvents(itemStatistics, this);
        getServer().getPluginManager().registerEvents(bossManager, this);
        getServer().getPluginManager().registerEvents(bossAnnouncer, this);
        getServer().getPluginManager().registerEvents(errorLogManager, this);

        craftManager.registerAll();
        fateLinkManager.startVisuals();
        bossManager.start();
        itemStatistics.start();

        PluginCommand command = getCommand("skyb");
        if (command == null) {
            getLogger().severe("Command 'skyb' is missing from plugin.yml");
            setEnabled(false);
            return;
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
    }

    @Override
    public void onDisable() {
        if (gravityMace != null) gravityMace.shutdown();
        if (fateLinkManager != null) {
            fateLinkManager.stopVisuals();
            fateLinkManager.clearAll();
        }
        if (activeItemListener != null) activeItemListener.getWorldEffects().restoreAll();
        if (bossManager != null) bossManager.stop();
        if (bossAnnouncer != null) bossAnnouncer.shutdown();
        if (itemStatistics != null) itemStatistics.shutdown();
        if (errorLogManager != null) errorLogManager.shutdown();
    }

    public CraftManager getCraftManager() { return craftManager; }
    public CooldownManager getCooldownManager() { return cooldownManager; }
    public FateLinkManager getFateLinkManager() { return fateLinkManager; }
    public AdminMenu getAdminMenu() { return adminMenu; }
    public DonorKitMenu getDonorKitMenu() { return donorKitMenu; }
    public BossManager getBossManager() { return bossManager; }
    public ItemStatistics getItemStatistics() { return itemStatistics; }
    public ErrorLogManager getErrorLogManager() { return errorLogManager; }
    public void openLootMenu(Player player) { lootManager.open(player); }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "help" -> {
                    sender.sendMessage("§e/skyb §7— панель");
                    sender.sendMessage("§e/skyb reload §7— перезагрузка");
                    sender.sendMessage("§e/skyb cooldowns clear <player> §7— сброс КД");
                    sender.sendMessage("§e/skyb fate info §7— связи");
                    sender.sendMessage("§e/skyb kits §7— донат-наборы");
                    sender.sendMessage("§e/skyb stats [игрок] §7— статистика использований предметов");
                    sender.sendMessage("§e/skyb errors §7— ошибки предметов");
                    sender.sendMessage("§e/skyb sound create <id> §7— добавить звук из sounds/<id>.ogg");
                    sender.sendMessage("§e/skyb sound list|build §7— список звуков / собрать resource pack");
                    sender.sendMessage("§e/skyb horn set <alarm|gather|journey> <sound-id> §7— назначить звук рогу");
                    sender.sendMessage("§e/skyb boss list [tracked|reconciled|orphan]|next <id>|cancel <id>|reconcile");
                    sender.sendMessage("§e/skyb boss summon <id>|tp <id>");
                    return true;
                }
                case "boss" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length >= 2 && args[1].equalsIgnoreCase("list")) {
                        String filter = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "all";
                        if (!List.of("all", "tracked", "reconciled", "orphan").contains(filter)) {
                            sender.sendMessage("§e/skyb boss list [tracked|reconciled|orphan]");
                            return true;
                        }
                        bossManager.listActive(sender, filter);
                    } else if (args.length == 2 && args[1].equalsIgnoreCase("reconcile")) {
                        bossManager.reconcileNow(sender);
                    } else if (args.length == 3 && args[1].equalsIgnoreCase("next")) {
                        bossManager.showNextSpawn(sender, args[2]);
                    } else if (args.length == 3 && args[1].equalsIgnoreCase("cancel")) {
                        if (!bossManager.cancelPendingSpawn(sender, args[2])) {
                            sender.sendMessage("§cБосс с таким ID не найден.");
                        }
                    } else if (args.length == 3 && args[1].equalsIgnoreCase("summon")
                            && sender instanceof Player player) {
                        if (!bossManager.summon(player, args[2])) {
                            sender.sendMessage("§cБосс с таким ID не найден.");
                        }
                    } else if (args.length == 3 && args[1].equalsIgnoreCase("tp")
                            && sender instanceof Player player) {
                        if (!bossManager.teleportToActiveBoss(player, args[2])) {
                            sender.sendMessage("§cАктивный босс с таким ID не найден.");
                        }
                    } else {
                        sender.sendMessage("§e/skyb boss list [tracked|reconciled|orphan]|next <id>|cancel <id>|reconcile");
                        sender.sendMessage("§e/skyb boss summon <id>|tp <id>");
                    }
                    return true;
                }
                case "errors" -> {
                    if (!requireAdmin(sender)) return true;
                    if (sender instanceof Player player) errorLogManager.open(player);
                    else errorLogManager.sendSummary(sender);
                    return true;
                }
                case "kits" -> {
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage("Откройте донат-наборы в игре: /skyb kits");
                        return true;
                    }
                    donorKitMenu.open(player);
                    return true;
                }
                case "reload" -> {
                    if (!sender.hasPermission(ADMIN_PERMISSION)) {
                        sender.sendMessage("§cНет прав.");
                        return true;
                    }
                    reloadConfig();
                    bossAnnouncer.reloadSettings();
                    bossManager.reload();
                    craftManager.registerAll();
                    fateLinkManager.stopVisuals();
                    fateLinkManager.startVisuals();
                    if (activeItemListener != null) activeItemListener.getWorldEffects().restoreAll();
                    sender.sendMessage("§aКонфиг перезагружен.");
                    return true;
                }
                case "cooldowns" -> {
                    if (!sender.hasPermission(ADMIN_PERMISSION)) { sender.sendMessage("§cНет прав."); return true; }
                    if (args.length >= 3 && args[1].equalsIgnoreCase("clear")) {
                        Player target = Bukkit.getPlayerExact(args[2]);
                        if (target == null) { sender.sendMessage("§cИгрок не найден."); return true; }
                        cooldownManager.clear(target);
                        sender.sendMessage("§aКД сброшены для " + target.getName());
                        target.getScheduler().run(this, task ->
                                target.sendMessage("§7Твои КД сброшены."), () -> {});
                        return true;
                    }
                    sender.sendMessage("§e/skyb cooldowns clear <player>");
                    return true;
                }
                case "fate" -> {
                    if (!sender.hasPermission(ADMIN_PERMISSION)) { sender.sendMessage("§cНет прав."); return true; }
                    List<FateLink> links = fateLinkManager.activeLinks();
                    if (links.isEmpty()) { sender.sendMessage("§7Нет связей."); return true; }
                    sender.sendMessage("§dСвязи (" + links.size() + "):");
                    for (FateLink link : links) {
                        long seconds = Math.max(0, (link.expiresAt - System.currentTimeMillis()) / 1000);
                        sender.sendMessage("§7- " + fateLinkManager.playerName(link.a) + " ↔ "
                                + fateLinkManager.playerName(link.b) + " (" + seconds + "с)");
                    }
                    return true;
                }
                case "stats" -> {
                    if (!sender.hasPermission(ADMIN_PERMISSION)) {
                        sender.sendMessage("§cНет прав.");
                        return true;
                    }
                    Player target;
                    if (args.length >= 2) {
                        target = Bukkit.getPlayerExact(args[1]);
                        if (target == null) {
                            sender.sendMessage("§cИгрок должен быть в сети.");
                            return true;
                        }
                    } else if (sender instanceof Player player) {
                        target = player;
                    } else {
                        sender.sendMessage("§e/skyb stats <игрок>");
                        return true;
                    }
                    itemStatistics.sendReport(sender, target);
                    return true;
                }
                case "sound" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length == 3 && args[1].equalsIgnoreCase("create")) {
                        hornSoundManager.createSound(sender, args[2].toLowerCase(Locale.ROOT));
                    } else if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
                        hornSoundManager.listSounds(sender);
                    } else if (args.length == 2 && args[1].equalsIgnoreCase("build")) {
                        hornSoundManager.buildResourcePack(sender);
                    } else {
                        sender.sendMessage("§e/skyb sound create <id> | list | build");
                    }
                    return true;
                }
                case "create" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length == 3 && args[1].equalsIgnoreCase("sound")) {
                        hornSoundManager.createSound(sender, args[2].toLowerCase(Locale.ROOT));
                    } else {
                        sender.sendMessage("§e/skyb create sound <id>");
                    }
                    return true;
                }
                case "horn" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length == 4 && args[1].equalsIgnoreCase("set")) {
                        hornSoundManager.setHornSound(sender, args[2], args[3].toLowerCase(Locale.ROOT));
                    } else {
                        sender.sendMessage("§e/skyb horn set <alarm|gather|journey> <sound-id>");
                    }
                    return true;
                }
                default -> sender.sendMessage("§cНеизвестная команда.");
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Используйте /skyb help.");
            return true;
        }
        if (!player.hasPermission(ADMIN_PERMISSION)) {
            player.sendMessage("§cНет прав.");
            return true;
        }
        adminMenu.openMain(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String subcommand : ALL_SUBCOMMANDS) {
                if (subcommand.startsWith(prefix)) out.add(subcommand);
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("cooldowns")) return List.of("clear");
        if (args.length == 2 && args[0].equalsIgnoreCase("sound")) return List.of("create", "list", "build");
        if (args.length == 2 && args[0].equalsIgnoreCase("create")) return List.of("sound");
        if (args.length == 2 && args[0].equalsIgnoreCase("horn")) return List.of("set");
        if (args.length == 2 && args[0].equalsIgnoreCase("boss")) {
            return List.of("list", "next", "cancel", "reconcile", "summon", "tp");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("boss")
                && args[1].equalsIgnoreCase("list")) {
            return List.of("tracked", "reconciled", "orphan");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("boss")
                && (args[1].equalsIgnoreCase("summon") || args[1].equalsIgnoreCase("tp")
                || args[1].equalsIgnoreCase("next") || args[1].equalsIgnoreCase("cancel"))) {
            return bossManager.bossIds();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("horn") && args[1].equalsIgnoreCase("set")) {
            return List.of("alarm", "gather", "journey");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("horn") && args[1].equalsIgnoreCase("set")) {
            return hornSoundManager.soundSuggestions();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("cooldowns") && args[1].equalsIgnoreCase("clear")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(player.getName());
            }
            return out;
        }
        return List.of();
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(ADMIN_PERMISSION)) return true;
        sender.sendMessage("§cНет прав.");
        return false;
    }
}
