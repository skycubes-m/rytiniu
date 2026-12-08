package ru.rytiniu;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

public final class AsyncConfigSaver {
    private final RytiniuPlugin plugin;
    private final Path configFile;
    private final Object configSnapshotLock = new Object();
    private final Object ioLock = new Object();
    private final ConcurrentLinkedQueue<IoOperation> operations = new ConcurrentLinkedQueue<>();
    private final ConcurrentHashMap<Path, String> pendingSnapshots = new ConcurrentHashMap<>();
    private final java.util.Set<Path> queuedSnapshots = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean workerScheduled = new AtomicBoolean();
    private volatile boolean closed;

    AsyncConfigSaver(RytiniuPlugin plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "config.yml").toPath().toAbsolutePath();
    }

    public void saveConfigAsync() {
        // Сериализация под локом — это единственное, что требует блокировки;
        // сама запись уходит в async-очередь, main-thread не ждёт I/O.
        String snapshot;
        synchronized (configSnapshotLock) {
            snapshot = plugin.getConfig().saveToString();
        }
        saveFileAsync(configFile.toFile(), snapshot);
    }

    public void saveFileAsync(File file, String yamlSnapshot) {
        Path path = file.toPath().toAbsolutePath();
        pendingSnapshots.put(path, yamlSnapshot);
        if (queuedSnapshots.add(path)) {
            enqueue(() -> writeLatestSnapshot(path));
        }
    }

    public void saveYamlAsync(File file, YamlConfiguration yaml) {
        saveFileAsync(file, yaml.saveToString());
    }

    public void updateYamlAsync(File file, Consumer<YamlConfiguration> update) {
        Path path = file.toPath().toAbsolutePath();
        enqueue(() -> {
            YamlConfiguration yaml = load(path);
            update.accept(yaml);
            write(path, yaml.saveToString());
        });
    }

    public void loadYamlAsync(File file, String fallbackYaml,
                              BiConsumer<YamlConfiguration, Boolean> loaded) {
        Path path = file.toPath().toAbsolutePath();
        enqueue(() -> {
            YamlConfiguration yaml = new YamlConfiguration();
            boolean fromFile = Files.isRegularFile(path);
            try {
                if (fromFile) {
                    yaml.load(path.toFile());
                } else if (fallbackYaml != null && !fallbackYaml.isBlank()) {
                    yaml.loadFromString(fallbackYaml);
                    write(path, yaml.saveToString());
                }
            } catch (IOException | InvalidConfigurationException exception) {
                plugin.getLogger().log(Level.SEVERE, "Could not load YAML file " + path, exception);
                if (fallbackYaml == null || fallbackYaml.isBlank()) return;
                fromFile = false;
                try {
                    yaml = new YamlConfiguration();
                    yaml.loadFromString(fallbackYaml);
                } catch (InvalidConfigurationException fallbackException) {
                    plugin.getLogger().log(Level.SEVERE, "Invalid fallback YAML for " + path, fallbackException);
                    return;
                }
            }
            loaded.accept(yaml, fromFile);
        });
    }

    public void flushSync() {
        closed = true;
        synchronized (ioLock) {
            drainOperations();
        }
    }

    private void enqueue(IoOperation operation) {
        if (closed) {
            plugin.getLogger().warning("AsyncConfigSaver is already closed; ignoring I/O operation");
            return;
        }
        operations.add(operation);
        scheduleWorker();
    }

    private void scheduleWorker() {
        if (!workerScheduled.compareAndSet(false, true)) return;
        try {
            Bukkit.getAsyncScheduler().runNow(plugin, task -> drainAsync());
        } catch (RejectedExecutionException exception) {
            workerScheduled.set(false);
            plugin.getLogger().log(Level.SEVERE, "Could not schedule asynchronous YAML I/O", exception);
        }
    }

    private void drainAsync() {
        synchronized (ioLock) {
            if (!closed) drainOperations();
            workerScheduled.set(false);
            if (!closed && !operations.isEmpty()) scheduleWorker();
        }
    }

    private void drainOperations() {
        IoOperation operation;
        while ((operation = operations.poll()) != null) {
            try {
                operation.run();
            } catch (IOException exception) {
                plugin.getLogger().log(Level.SEVERE, "Asynchronous YAML I/O failed", exception);
            } catch (InvalidConfigurationException exception) {
                plugin.getLogger().log(Level.SEVERE, "Invalid YAML during asynchronous I/O", exception);
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.SEVERE, "Asynchronous YAML task failed", exception);
            }
        }
    }

    private void writeLatestSnapshot(Path path) throws IOException {
        String snapshot = pendingSnapshots.remove(path);
        if (snapshot != null) write(path, snapshot);
        queuedSnapshots.remove(path);
        if (pendingSnapshots.containsKey(path) && queuedSnapshots.add(path)) {
            operations.add(() -> writeLatestSnapshot(path));
        }
    }

    private YamlConfiguration load(Path path) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        if (Files.isRegularFile(path)) yaml.load(path.toFile());
        return yaml;
    }

    private void write(Path path, String contents) throws IOException {
        Path parent = path.getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(path, contents, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
    }

    @FunctionalInterface
    private interface IoOperation {
        void run() throws IOException, InvalidConfigurationException;
    }
}