package ru.rytiniu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import io.papermc.paper.event.player.AsyncChatEvent;

public final class RytiniuPlugin extends JavaPlugin implements Listener {
    public static final String ADMIN_PERMISSION = "rytiniu.admin";
    private static final List<String> ALL_SUBCOMMANDS = List.of(
            "help", "reload", "cooldowns", "fate", "kits", "stats", "sound", "horn", "create",
            "errors", "key", "test", "items"
    );

    private AdminMenu adminMenu;
    private LootManager lootManager;
    private KeyManager keyManager;
    private CraftManager craftManager;
    private CooldownManager cooldownManager;
    private FateLinkManager fateLinkManager;
    private ActiveItemListener activeItemListener;
    private GravityMace gravityMace;
    private DonorKitMenu donorKitMenu;
    private ItemStatistics itemStatistics;
    private HornSoundManager hornSoundManager;
    private ErrorLogManager errorLogManager;
    private MenuManager menuManager;
    private NewYearManager newYearManager;
    private AsyncConfigSaver asyncConfigSaver;
    private ProfileCommand profileCommand;
    private RulesCommand rulesCommand;
    private ProfileMenu profileMenu;
    private LootboxCommand lootboxCommand;
    private ContractManager contractManager;
    private ContractCommand contractCommand;
    private ItemSettingsManager itemSettingsManager;
    private ItemSettingsMenu itemSettingsMenu;
    private TestArenaManager testArenaManager;
    private EconomyHook economyHook;
    private RytiniuPlaceholders placeholders;
    private final Map<UUID, Consumer<String>> chatInputs = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        asyncConfigSaver = new AsyncConfigSaver(this);
        cooldownManager = new CooldownManager(this);
        fateLinkManager = new FateLinkManager(this, cooldownManager);
        craftManager = new CraftManager(this);
        adminMenu = new AdminMenu(this, craftManager, cooldownManager, fateLinkManager);
        lootManager = new LootManager(this);
        keyManager = new KeyManager(this);
        donorKitMenu = new DonorKitMenu(this);
        activeItemListener = new ActiveItemListener(this);
        gravityMace = new GravityMace(this);
        itemStatistics = new ItemStatistics(this);
        hornSoundManager = new HornSoundManager(this);
        errorLogManager = new ErrorLogManager(this);
        menuManager = new MenuManager(this);
        newYearManager = new NewYearManager(this);
        profileCommand = new ProfileCommand(this);
        rulesCommand = new RulesCommand(this);
        profileMenu = new ProfileMenu(this);
        lootboxCommand = new LootboxCommand(this);
        contractManager = new ContractManager(this);
        contractCommand = new ContractCommand(this);
        itemSettingsManager = new ItemSettingsManager(this);
        itemSettingsMenu = new ItemSettingsMenu(this);
        testArenaManager = new TestArenaManager(this);
        economyHook = new EconomyHook();

        getServer().getPluginManager().registerEvents(this, this); // для onChat
        getServer().getPluginManager().registerEvents(cooldownManager, this);
        getServer().getPluginManager().registerEvents(adminMenu, this);
        getServer().getPluginManager().registerEvents(gravityMace, this);
        getServer().getPluginManager().registerEvents(fateLinkManager, this);
        getServer().getPluginManager().registerEvents(new WindPowderMenu(this), this);
        getServer().getPluginManager().registerEvents(lootManager, this);
        getServer().getPluginManager().registerEvents(keyManager, this);
        getServer().getPluginManager().registerEvents(donorKitMenu, this);
        getServer().getPluginManager().registerEvents(new ConsumableItemListener(this), this);
        getServer().getPluginManager().registerEvents(new UtilityItemListener(this), this);
        getServer().getPluginManager().registerEvents(new HornListener(this), this);
        getServer().getPluginManager().registerEvents(activeItemListener, this);
        getServer().getPluginManager().registerEvents(activeItemListener.getWorldEffects(), this);
        getServer().getPluginManager().registerEvents(new CombatItemListener(this), this);
        getServer().getPluginManager().registerEvents(itemStatistics, this);
        getServer().getPluginManager().registerEvents(errorLogManager, this);
        getServer().getPluginManager().registerEvents(menuManager, this);
        getServer().getPluginManager().registerEvents(newYearManager, this);
        getServer().getPluginManager().registerEvents(profileMenu, this);
        getServer().getPluginManager().registerEvents(contractManager, this);
        getServer().getPluginManager().registerEvents(itemSettingsMenu, this);

        craftManager.registerAll();
        fateLinkManager.startVisuals();
        itemStatistics.start();
        newYearManager.start();

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholders = new RytiniuPlaceholders(this);
            placeholders.register();
            getLogger().info("PlaceholderAPI hook registered.");
        }

        PluginCommand command = getCommand("skyb");
        if (command == null) { getLogger().severe("Command 'skyb' is missing"); setEnabled(false); return; }
        command.setExecutor(this); command.setTabCompleter(this);

        PluginCommand menuCommand = getCommand("menu");
        if (menuCommand == null) { getLogger().severe("Command 'menu' is missing"); setEnabled(false); return; }
        menuCommand.setExecutor(menuManager); menuCommand.setTabCompleter(menuManager);

        PluginCommand newYearCommand = getCommand("ny");
        if (newYearCommand == null) { getLogger().severe("Command 'ny' is missing"); setEnabled(false); return; }
        newYearCommand.setExecutor(newYearManager); newYearCommand.setTabCompleter(newYearManager);

        PluginCommand profilePluginCommand = getCommand("profile");
        if (profilePluginCommand == null) { getLogger().severe("Command 'profile' is missing"); setEnabled(false); return; }
        profilePluginCommand.setExecutor(profileCommand); profilePluginCommand.setTabCompleter(profileCommand);

        PluginCommand rulesPluginCommand = getCommand("rules");
        if (rulesPluginCommand == null) { getLogger().severe("Command 'rules' is missing"); setEnabled(false); return; }
        rulesPluginCommand.setExecutor(rulesCommand); rulesPluginCommand.setTabCompleter(rulesCommand);

        PluginCommand lootboxPluginCommand = getCommand("lootbox");
        if (lootboxPluginCommand == null) { getLogger().severe("Command 'lootbox' is missing"); setEnabled(false); return; }
        lootboxPluginCommand.setExecutor(lootboxCommand); lootboxPluginCommand.setTabCompleter(lootboxCommand);

        PluginCommand contractPluginCommand = getCommand("contract");
        if (contractPluginCommand == null) { getLogger().severe("Command 'contract' is missing"); setEnabled(false); return; }
        contractPluginCommand.setExecutor(contractCommand); contractPluginCommand.setTabCompleter(contractCommand);
    }

    @Override
    public void onDisable() {
        if (lootManager != null) lootManager.shutdownWorldAnimations();
        if (gravityMace != null) gravityMace.shutdown();
        if (fateLinkManager != null) { fateLinkManager.stopVisuals(); fateLinkManager.clearAll(); }
        if (activeItemListener != null) activeItemListener.getWorldEffects().restoreAll();
        if (itemStatistics != null) itemStatistics.shutdown();
        if (errorLogManager != null) errorLogManager.shutdown();
        if (newYearManager != null) newYearManager.shutdown();
        if (cooldownManager != null) cooldownManager.shutdown();
        if (testArenaManager != null) testArenaManager.shutdown();
        if (placeholders != null) { try { placeholders.unregister(); } catch (Throwable ignored) {} }
        if (asyncConfigSaver != null) asyncConfigSaver.flushSync();
    }

    public CraftManager getCraftManager() { return craftManager; }
    public CooldownManager getCooldownManager() { return cooldownManager; }
    public FateLinkManager getFateLinkManager() { return fateLinkManager; }
    public AdminMenu getAdminMenu() { return adminMenu; }
    public DonorKitMenu getDonorKitMenu() { return donorKitMenu; }
    public ItemStatistics getItemStatistics() { return itemStatistics; }
    public ErrorLogManager getErrorLogManager() { return errorLogManager; }
    public AsyncConfigSaver getAsyncConfigSaver() { return asyncConfigSaver; }
    public LootManager getLootManager() { return lootManager; }
    public KeyManager getKeyManager() { return keyManager; }
    public ProfileMenu getProfileMenu() { return profileMenu; }
    public ContractManager getContractManager() { return contractManager; }
    public ItemSettingsManager getItemSettingsManager() { return itemSettingsManager; }
    public ItemSettingsMenu getItemSettingsMenu() { return itemSettingsMenu; }
    public TestArenaManager getTestArenaManager() { return testArenaManager; }
    public EconomyHook getEconomyHook() { return economyHook; }
    public void saveConfigAsync() { asyncConfigSaver.saveConfigAsync(); }
    public void openLootMenu(Player player) { lootManager.open(player); }

    /** Запустить ввод строки в чат (для live-редактора). */
    public void startChatInput(Player player, Consumer<String> onInput) {
        chatInputs.put(player.getUniqueId(), onInput);
    }

    @EventHandler
    public void onChat(AsyncChatEvent event) {
        Consumer<String> consumer = chatInputs.remove(event.getPlayer().getUniqueId());
        if (consumer == null) return;
        event.setCancelled(true);
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message());
        event.getPlayer().getScheduler().run(this, task -> consumer.accept(msg), () -> {});
    }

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
                    sender.sendMessage("§e/skyb stats [игрок] §7— статистика");
                    sender.sendMessage("§e/skyb errors §7— ошибки предметов");
                    sender.sendMessage("§e/skyb key give <player> <box> <rarity> [amount] §7— выдать ключ");
                    sender.sendMessage("§e/skyb test <enter|exit> §7— тест-арена");
                    sender.sendMessage("§e/skyb items §7— live-редактор предметов");
                    sender.sendMessage("§e/skyb sound create <id> §7— звук");
                    sender.sendMessage("§e/skyb sound list|build §7— звуки / resource pack");
                    sender.sendMessage("§e/skyb horn set <alarm|gather|journey> <sound-id> §7— звук рога");
                    sender.sendMessage("§e/profile [игрок] §7— профиль");
                    sender.sendMessage("§e/lootbox §7— меню лутбоксов (ключи)");
                    sender.sendMessage("§e/contract §7— ежедневные контракты");
                    sender.sendMessage("§e/rules §7— правила");
                    return true;
                }
                case "errors" -> {
                    if (!requireAdmin(sender)) return true;
                    if (sender instanceof Player player) errorLogManager.open(player);
                    else errorLogManager.sendSummary(sender);
                    return true;
                }
                case "kits" -> {
                    if (!(sender instanceof Player player)) { sender.sendMessage("Откройте в игре: /skyb kits"); return true; }
                    donorKitMenu.open(player);
                    return true;
                }
                case "reload" -> {
                    if (!sender.hasPermission(ADMIN_PERMISSION)) { sender.sendMessage("§cНет прав."); return true; }
                    reloadConfig();
                    craftManager.registerAll();
                    fateLinkManager.stopVisuals();
                    fateLinkManager.startVisuals();
                    itemSettingsManager.reload();
                    contractManager.reload();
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
                        target.getScheduler().run(this, task -> target.sendMessage("§7Твои КД сброшены."), () -> {});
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
                    if (!sender.hasPermission(ADMIN_PERMISSION)) { sender.sendMessage("§cНет прав."); return true; }
                    Player target;
                    if (args.length >= 2) {
                        target = Bukkit.getPlayerExact(args[1]);
                        if (target == null) { sender.sendMessage("§cИгрок должен быть в сети."); return true; }
                    } else if (sender instanceof Player player) target = player;
                    else { sender.sendMessage("§e/skyb stats <игрок>"); return true; }
                    itemStatistics.sendReport(sender, target);
                    return true;
                }
                case "key" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length >= 5 && args[1].equalsIgnoreCase("give")) {
                        Player target = Bukkit.getPlayerExact(args[2]);
                        if (target == null) { sender.sendMessage("§cИгрок не найден."); return true; }
                        String boxId = args[3].toLowerCase(Locale.ROOT);
                        ItemRarity rarity = ItemRarity.fromId(args[4]);
                        int amount = 1;
                        if (args.length >= 6) {
                            try { amount = Math.max(1, Math.min(64, Integer.parseInt(args[5]))); }
                            catch (NumberFormatException ignored) {}
                        }
                        for (int i = 0; i < amount; i++) keyManager.giveKey(target, boxId, rarity);
                        sender.sendMessage("§aВыдано ключей: " + amount + " (" + boxId + ", " + rarity.name() + ") → " + target.getName());
                        return true;
                    }
                    sender.sendMessage("§e/skyb key give <player> <box> <rarity> [amount]");
                    return true;
                }
                case "test" -> {
                    if (!requireAdmin(sender)) return true;
                    if (!(sender instanceof Player player)) { sender.sendMessage("Только в игре."); return true; }
                    if (args.length >= 2 && args[1].equalsIgnoreCase("exit")) testArenaManager.exit(player);
                    else testArenaManager.enter(player);
                    return true;
                }
                case "items" -> {
                    if (!requireAdmin(sender)) return true;
                    if (!(sender instanceof Player player)) { sender.sendMessage("Только в игре."); return true; }
                    itemSettingsMenu.openList(player);
                    return true;
                }
                case "sound" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length == 3 && args[1].equalsIgnoreCase("create")) hornSoundManager.createSound(sender, args[2].toLowerCase(Locale.ROOT));
                    else if (args.length == 2 && args[1].equalsIgnoreCase("list")) hornSoundManager.listSounds(sender);
                    else if (args.length == 2 && args[1].equalsIgnoreCase("build")) hornSoundManager.buildResourcePack(sender);
                    else sender.sendMessage("§e/skyb sound create <id> | list | build");
                    return true;
                }
                case "create" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length == 3 && args[1].equalsIgnoreCase("sound")) hornSoundManager.createSound(sender, args[2].toLowerCase(Locale.ROOT));
                    else sender.sendMessage("§e/skyb create sound <id>");
                    return true;
                }
                case "horn" -> {
                    if (!requireAdmin(sender)) return true;
                    if (args.length == 4 && args[1].equalsIgnoreCase("set")) hornSoundManager.setHornSound(sender, args[2], args[3].toLowerCase(Locale.ROOT));
                    else sender.sendMessage("§e/skyb horn set <alarm|gather|journey> <sound-id>");
                    return true;
                }
                default -> sender.sendMessage("§cНеизвестная команда.");
            }
            return true;
        }
        if (!(sender instanceof Player player)) { sender.sendMessage("Используйте /skyb help."); return true; }
        if (!player.hasPermission(ADMIN_PERMISSION)) { player.sendMessage("§cНет прав."); return true; }
        adminMenu.openMain(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String subcommand : ALL_SUBCOMMANDS) if (subcommand.startsWith(prefix)) out.add(subcommand);
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("cooldowns")) return List.of("clear");
        if (args.length == 2 && args[0].equalsIgnoreCase("sound")) return List.of("create", "list", "build");
        if (args.length == 2 && args[0].equalsIgnoreCase("create")) return List.of("sound");
        if (args.length == 2 && args[0].equalsIgnoreCase("horn")) return List.of("set");
        if (args.length == 2 && args[0].equalsIgnoreCase("key")) return List.of("give");
        if (args.length == 2 && args[0].equalsIgnoreCase("test")) return List.of("enter", "exit");
        if (args.length == 3 && args[0].equalsIgnoreCase("horn") && args[1].equalsIgnoreCase("set"))
            return List.of("alarm", "gather", "journey");
        if (args.length == 4 && args[0].equalsIgnoreCase("horn") && args[1].equalsIgnoreCase("set"))
            return hornSoundManager.soundSuggestions();
        if (args.length == 3 && args[0].equalsIgnoreCase("cooldowns") && args[1].equalsIgnoreCase("clear")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers())
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(player.getName());
            return out;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("key") && args[1].equalsIgnoreCase("give")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers())
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(player.getName());
            return out;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("key") && args[1].equalsIgnoreCase("give"))
            return lootManager.knownBoxIds();
        if (args.length == 5 && args[0].equalsIgnoreCase("key") && args[1].equalsIgnoreCase("give"))
            return List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY");
        if (args.length == 6 && args[0].equalsIgnoreCase("key") && args[1].equalsIgnoreCase("give"))
            return List.of("1", "5", "10", "64");
        return List.of();
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(ADMIN_PERMISSION)) return true;
        sender.sendMessage("§cНет прав.");
        return false;
    }
}