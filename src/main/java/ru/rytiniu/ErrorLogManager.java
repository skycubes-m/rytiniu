package ru.rytiniu;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

public final class ErrorLogManager implements Listener {
    private static final int PAGE_SIZE = 45;
    private static final int MAX_RECENT_ERRORS = 500;
    private static final int FLUSH_EVERY = 50;
    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                    .withZone(ZoneId.systemDefault());

    private final RytiniuPlugin plugin;
    private final Path logFile;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Rytiniu-ErrorLog");
        thread.setDaemon(true);
        return thread;
    });
    private final Object historyLock = new Object();
    private final Deque<ErrorRecord> recentErrors = new ArrayDeque<>();
    private final Map<String, Long> countsByItem = new HashMap<>();
    private long totalErrors;

    // Буферизованная запись: держим открытый writer и flush'им пачками,
    // чтобы не открывать/закрывать файл на каждую ошибку.
    private final Object writerLock = new Object();
    private BufferedWriter logWriter;
    private final AtomicInteger pendingWrites = new AtomicInteger();

    public ErrorLogManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.logFile = plugin.getDataFolder().toPath().resolve("errors.log");
        loadExistingErrors();
    }

    public void runItemAction(ItemStack item, String action, Player player, Runnable handler) {
        String itemId = getItemId(item);
        if (itemId == null) {
            handler.run();
            return;
        }

        long startNanos = System.nanoTime();
        try {
            handler.run();
        } catch (RuntimeException exception) {
            recordItemFailure(itemId, action, player, exception);
            if (player != null) {
                player.getScheduler().run(plugin, task -> {
                    if (player.isOnline()) {
                        player.sendMessage("§cОшибка при использовании предмета «" + itemId
                                + "». Она сохранена в errors.log.");
                    }
                }, () -> {});
            }
        } finally {
            long elapsedNanos = System.nanoTime() - startNanos;
            // Диагностика «тяжёлых» предметов: если обработчик занял > 5 мс — пишем warning.
            if (elapsedNanos > 5_000_000L) {
                plugin.getLogger().warning("Slow item action: item=" + itemId
                        + ", action=" + action
                        + ", took " + (elapsedNanos / 1_000_000.0) + " ms");
            }
        }
    }

    public void open(Player player) {
        open(player, 0);
    }

    public void sendSummary(CommandSender sender) {
        Map<String, Long> counts;
        long total;
        synchronized (historyLock) {
            counts = new HashMap<>(countsByItem);
            total = totalErrors;
        }
        sender.sendMessage("§cОшибок предметов: " + total);
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(10)
                .forEach(entry -> sender.sendMessage("§7- " + entry.getKey()
                        + ": §f" + entry.getValue()));
    }

    public void shutdown() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
                writer.shutdownNow();
                plugin.getLogger().warning("Error log writer did not finish within five seconds.");
            }
        } catch (InterruptedException exception) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
        synchronized (writerLock) {
            if (logWriter != null) {
                try {
                    logWriter.flush();
                    logWriter.close();
                } catch (IOException exception) {
                    plugin.getLogger().log(Level.SEVERE,
                            "Could not close error log writer", exception);
                }
                logWriter = null;
            }
        }
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ErrorMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) return;

        int slot = event.getRawSlot();
        if (slot == 45) {
            open(player, Math.max(0, holder.page - 1));
        } else if (slot == 51) {
            open(player, holder.page);
        } else if (slot == 53) {
            open(player, holder.page + 1);
        } else if (slot >= 0 && slot < PAGE_SIZE
                && slot < holder.pageErrors.size()) {
            showDetails(player, holder.pageErrors.get(slot));
        }
    }

    private void recordItemFailure(String itemId, String action,
                                   Player player, RuntimeException exception) {
        StringWriter stack = new StringWriter();
        exception.printStackTrace(new PrintWriter(stack));
        ErrorRecord record = new ErrorRecord(Instant.now(), itemId, action,
                player == null ? "unknown" : player.getName(), exception.getClass().getName(),
                exception.getMessage() == null ? "" : exception.getMessage(),
                stack.toString());

        synchronized (historyLock) {
            totalErrors++;
            countsByItem.merge(itemId, 1L, Long::sum);
            recentErrors.addFirst(record);
            while (recentErrors.size() > MAX_RECENT_ERRORS) recentErrors.removeLast();
        }

        plugin.getLogger().log(Level.SEVERE,
                "Item action failed: item=" + itemId + ", action=" + action
                        + ", player=" + (player == null ? "unknown" : player.getName()), exception);
        try {
            writer.execute(() -> appendError(record));
        } catch (RejectedExecutionException writeError) {
            plugin.getLogger().log(Level.SEVERE,
                    "Could not queue error-log entry for " + itemId, writeError);
        }
    }

    private void appendError(ErrorRecord record) {
        String line = String.join("\t",
                record.timestamp().toString(),
                escape(record.itemId()),
                escape(record.action()),
                escape(record.playerName()),
                escape(record.exceptionType()),
                escape(record.message()),
                escape(record.stackTrace())) + System.lineSeparator();
        try {
            synchronized (writerLock) {
                if (logWriter == null) {
                    Files.createDirectories(logFile.getParent());
                    logWriter = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
                logWriter.write(line);
                if (pendingWrites.incrementAndGet() >= FLUSH_EVERY) {
                    logWriter.flush();
                    pendingWrites.set(0);
                }
            }
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE,
                    "Could not write item error to " + logFile, exception);
        }
    }

    private void loadExistingErrors() {
        if (!Files.exists(logFile)) return;
        try (BufferedReader reader = Files.newBufferedReader(logFile, StandardCharsets.UTF_8)) {
            String line;
            long lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String[] fields = line.split("\t", 7);
                if (fields.length != 7) {
                    plugin.getLogger().warning("Skipping malformed errors.log line " + lineNumber);
                    continue;
                }
                try {
                    ErrorRecord record = new ErrorRecord(Instant.parse(fields[0]),
                            unescape(fields[1]), unescape(fields[2]), unescape(fields[3]),
                            unescape(fields[4]), unescape(fields[5]), unescape(fields[6]));
                    synchronized (historyLock) {
                        totalErrors++;
                        countsByItem.merge(record.itemId(), 1L, Long::sum);
                        recentErrors.addFirst(record);
                        while (recentErrors.size() > MAX_RECENT_ERRORS) recentErrors.removeLast();
                    }
                } catch (RuntimeException exception) {
                    plugin.getLogger().log(Level.WARNING,
                            "Skipping unreadable errors.log line " + lineNumber, exception);
                }
            }
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE, "Could not read " + logFile, exception);
        }
    }

    private void open(Player player, int requestedPage) {
        if (!player.hasPermission(RytiniuPlugin.ADMIN_PERMISSION)) {
            player.sendMessage("§cНедостаточно прав.");
            return;
        }

        List<ErrorRecord> errors;
        Map<String, Long> counts;
        long count;
        int itemCount;
        synchronized (historyLock) {
            errors = new ArrayList<>(recentErrors);
            counts = new HashMap<>(countsByItem);
            count = totalErrors;
            itemCount = countsByItem.size();
        }
        int maxPage = errors.isEmpty() ? 0 : (errors.size() - 1) / PAGE_SIZE;
        int page = Math.max(0, Math.min(requestedPage, maxPage));
        int start = page * PAGE_SIZE;
        List<ErrorRecord> pageErrors = errors.subList(start,
                Math.min(start + PAGE_SIZE, errors.size()));

        ErrorMenuHolder holder = new ErrorMenuHolder(page, pageErrors);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("Ошибки предметов (" + count + ")", NamedTextColor.DARK_RED));
        holder.inventory = inventory;
        for (int slot = 0; slot < pageErrors.size(); slot++) {
            ErrorRecord error = pageErrors.get(slot);
            inventory.setItem(slot, errorItem(error, counts.getOrDefault(error.itemId(), 0L)));
        }
        inventory.setItem(45, button(Material.ARROW, "Предыдущая страница"));
        inventory.setItem(49, button(Material.COMPARATOR,
                "Всего ошибок: " + count + " | Предметов: " + itemCount));
        inventory.setItem(51, button(Material.CLOCK, "Обновить"));
        inventory.setItem(53, button(Material.ARROW, "Следующая страница"));
        player.openInventory(inventory);
    }

    private ItemStack errorItem(ErrorRecord error, long itemErrorCount) {
        ItemStack item = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(error.itemId() + " — " + error.exceptionType(),
                    NamedTextColor.RED));
            meta.lore(List.of(
                    Component.text(DISPLAY_TIME.format(error.timestamp()), NamedTextColor.GRAY),
                    Component.text("Игрок: " + error.playerName(), NamedTextColor.GRAY),
                    Component.text("Действие: " + error.action(), NamedTextColor.GRAY),
                    Component.text("Ошибок этого предмета: " + itemErrorCount, NamedTextColor.GRAY),
                    Component.text(shorten(error.message(), 120), NamedTextColor.YELLOW),
                    Component.text("Нажмите, чтобы открыть stack trace.", NamedTextColor.AQUA)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack button(Material material, String label) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.itemName(Component.text(label, NamedTextColor.YELLOW));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void showDetails(Player player, ErrorRecord error) {
        player.sendMessage(Component.text("Ошибка предмета: " + error.itemId(),
                NamedTextColor.RED));
        player.sendMessage(Component.text("Время: " + DISPLAY_TIME.format(error.timestamp())
                + " | Игрок: " + error.playerName() + " | Действие: " + error.action(),
                NamedTextColor.GRAY));
        player.sendMessage(Component.text(error.exceptionType() + ": " + error.message(),
                NamedTextColor.YELLOW));
        for (String line : error.stackTrace().split("\\R")) {
            player.sendMessage(Component.text(line, NamedTextColor.DARK_GRAY));
        }
    }

    private String getItemId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        var data = item.getItemMeta().getPersistentDataContainer();
        String configuredId = data.get(AdminMenu.ITEM_ID_KEY, PersistentDataType.STRING);
        if (configuredId != null && !configuredId.isBlank()) return configuredId;
        for (var key : data.getKeys()) {
            if (key.getNamespace().equals("rytiniu")
                    && !key.equals(AdminMenu.ITEM_RARITY_KEY)) return key.getKey();
        }
        return null;
    }

    private String escape(String value) {
        return value.replace("\\", "\\\\").replace("\t", "\\t")
                .replace("\r", "\\r").replace("\n", "\\n");
    }

    private String unescape(String value) {
        StringBuilder decoded = new StringBuilder(value.length());
        boolean escaped = false;
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (!escaped && current == '\\') {
                escaped = true;
                continue;
            }
            if (escaped) {
                decoded.append(switch (current) {
                    case 't' -> '\t';
                    case 'r' -> '\r';
                    case 'n' -> '\n';
                    case '\\' -> '\\';
                    default -> current;
                });
                escaped = false;
            } else {
                decoded.append(current);
            }
        }
        if (escaped) decoded.append('\\');
        return decoded.toString();
    }

    private String shorten(String value, int maxLength) {
        return value.length() <= maxLength
                ? value : value.substring(0, maxLength - 1) + "…";
    }

    private record ErrorRecord(Instant timestamp, String itemId, String action,
                               String playerName, String exceptionType,
                               String message, String stackTrace) {}

    private static final class ErrorMenuHolder implements InventoryHolder {
        private final int page;
        private final List<ErrorRecord> pageErrors;
        private Inventory inventory;

        private ErrorMenuHolder(int page, List<ErrorRecord> pageErrors) {
            this.page = page;
            this.pageErrors = List.copyOf(pageErrors);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}