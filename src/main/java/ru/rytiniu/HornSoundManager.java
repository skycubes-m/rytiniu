package ru.rytiniu;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

final class HornSoundManager {
    private static final int MAX_SOUND_COUNT = 64;
    private static final long MAX_SOUND_BYTES = 20L * 1024 * 1024;
    private static final String CUSTOM_SOUNDS_PATH = "horns.custom-sounds";
    private static final List<String> HORN_TYPES = List.of("alarm", "gather", "journey");

    private final RytiniuPlugin plugin;
    private final Path soundDirectory;
    private final Path resourcePackPath;

    HornSoundManager(RytiniuPlugin plugin) {
        this.plugin = plugin;
        Path dataDirectory = plugin.getDataFolder().toPath();
        soundDirectory = dataDirectory.resolve("sounds").normalize();
        resourcePackPath = dataDirectory.resolve("rytiniu-resource-pack.zip").normalize();
        try {
            Files.createDirectories(soundDirectory);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not create sound directory " + soundDirectory, exception);
        }
    }

    void createSound(CommandSender sender, String id) {
        if (!isValidId(id)) {
            sender.sendMessage("§cID звука должен содержать только строчные a-z, цифры, _ или - (до 48 символов).");
            return;
        }

        Path source;
        try {
            source = resolveSource(id);
            if (!Files.isRegularFile(source) || Files.size(source) == 0) {
                sender.sendMessage("§cФайл не найден или пуст: plugins/Rytiniu/sounds/" + id + ".ogg");
                return;
            }
            if (Files.size(source) > MAX_SOUND_BYTES) {
                sender.sendMessage("§cРазмер .ogg не должен превышать 20 МБ.");
                return;
            }
        } catch (IOException exception) {
            sender.sendMessage("§cНе удалось проверить файл звука: " + exception.getMessage());
            return;
        }

        List<String> soundIds = new ArrayList<>(plugin.getConfig().getStringList(CUSTOM_SOUNDS_PATH));
        if (!soundIds.contains(id)) {
            if (soundIds.size() >= MAX_SOUND_COUNT) {
                sender.sendMessage("§cДостигнут лимит в " + MAX_SOUND_COUNT + " пользовательских звуков.");
                return;
            }
            soundIds.add(id);
            plugin.getConfig().set(CUSTOM_SOUNDS_PATH, soundIds);
            plugin.saveConfigAsync();
        }

        sender.sendMessage("§eДобавляю звук и собираю resource pack...");
        buildResourcePack(sender, List.copyOf(soundIds));
    }

    void listSounds(CommandSender sender) {
        List<String> soundIds = plugin.getConfig().getStringList(CUSTOM_SOUNDS_PATH);
        if (soundIds.isEmpty()) {
            sender.sendMessage("§7Звуков пока нет. Положите .ogg в plugins/Rytiniu/sounds/ и используйте /skyb sound create <id>.");
            return;
        }
        sender.sendMessage("§bЗвуки Rytiniu:");
        for (String id : soundIds) sender.sendMessage("§7• §f" + id + " §8(rytiniu:horns/" + id + ")");
    }

    List<String> soundSuggestions() {
        return plugin.getConfig().getStringList(CUSTOM_SOUNDS_PATH).stream()
                .map(id -> "rytiniu:horns/" + id)
                .toList();
    }

    void setHornSound(CommandSender sender, String horn, String soundId) {
        String hornType = horn.toLowerCase(Locale.ROOT);
        if (!HORN_TYPES.contains(hornType)) {
            sender.sendMessage("§cТип рога: alarm, gather или journey.");
            return;
        }
        if (!isValidSoundKey(soundId)) {
            sender.sendMessage("§cНеверный ID звука. Пример: rytiniu:horns/alarm");
            return;
        }
        if (soundId.startsWith("rytiniu:")) {
            if (!soundId.startsWith("rytiniu:horns/")) {
                sender.sendMessage("§cСначала зарегистрируйте этот звук командой /skyb sound create <id>.");
                return;
            }
            String id = soundId.substring("rytiniu:horns/".length());
            if (!plugin.getConfig().getStringList(CUSTOM_SOUNDS_PATH).contains(id)) {
                sender.sendMessage("§cСначала зарегистрируйте этот звук командой /skyb sound create <id>.");
                return;
            }
        }

        plugin.getConfig().set("horns.sounds." + hornType, soundId);
        plugin.saveConfigAsync();
        sender.sendMessage("§aЗвук рога " + hornType + " установлен: §f" + soundId);
    }

    void buildResourcePack(CommandSender sender) {
        buildResourcePack(sender, List.copyOf(plugin.getConfig().getStringList(CUSTOM_SOUNDS_PATH)));
    }

    private void buildResourcePack(CommandSender sender, List<String> soundIds) {
        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            try {
                writeResourcePack(soundIds);
                send(sender, "§aResource pack собран: §f" + resourcePackPath);
                send(sender, "§eРазместите ZIP по HTTPS и выдайте игрокам как server resource pack.");
            } catch (IOException exception) {
                plugin.getLogger().severe("Could not build horn sound resource pack: " + exception.getMessage());
                send(sender, "§cОшибка сборки resource pack: " + exception.getMessage());
            }
        });
    }

    private void writeResourcePack(List<String> soundIds) throws IOException {
        if (soundIds.size() > MAX_SOUND_COUNT) {
            throw new IOException("registered sound count exceeds " + MAX_SOUND_COUNT);
        }
        Path temporaryPack = Files.createTempFile(soundDirectory, "resource-pack-", ".zip");
        try {
            try (OutputStream output = new BufferedOutputStream(Files.newOutputStream(temporaryPack));
                 ZipOutputStream zip = new ZipOutputStream(output)) {
                addText(zip, "pack.mcmeta", """
                        {
                          "pack": {
                            "description": "Rytiniu horn sounds",
                            "min_format": 88,
                            "max_format": 9999
                          }
                        }
                        """);
                addText(zip, "assets/rytiniu/sounds.json", createSoundsJson(soundIds));
                long totalBytes = 0;
                for (String id : soundIds) {
                    if (!isValidId(id)) throw new IOException("invalid registered sound ID: " + id);
                    Path source = resolveSource(id);
                    if (!Files.isRegularFile(source)) throw new IOException("missing source file: " + source);
                    long soundBytes = Files.size(source);
                    if (soundBytes == 0) throw new IOException("sound file is empty: " + source.getFileName());
                    if (soundBytes > MAX_SOUND_BYTES) {
                        throw new IOException("sound file exceeds 20 MB: " + source.getFileName());
                    }
                    totalBytes += soundBytes;
                    if (totalBytes > 100L * 1024 * 1024) {
                        throw new IOException("total sound data exceeds 100 MB");
                    }
                    zip.putNextEntry(new ZipEntry("assets/rytiniu/sounds/horns/" + id + ".ogg"));
                    Files.copy(source, zip);
                    zip.closeEntry();
                }
            }
            try {
                Files.move(temporaryPack, resourcePackPath, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryPack, resourcePackPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporaryPack);
        }
    }

    private static String createSoundsJson(List<String> soundIds) throws IOException {
        StringBuilder json = new StringBuilder("{\n");
        for (int i = 0; i < soundIds.size(); i++) {
            String id = soundIds.get(i);
            if (!isValidId(id)) throw new IOException("invalid registered sound ID: " + id);
            json.append("  \"horns/").append(id).append("\": {\"sounds\": [{\"name\": \"rytiniu:horns/")
                    .append(id).append("\", \"stream\": true}]}");
            if (i + 1 < soundIds.size()) json.append(',');
            json.append('\n');
        }
        return json.append("}\n").toString();
    }

    private static void addText(ZipOutputStream zip, String path, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private Path resolveSource(String id) throws IOException {
        Path source = soundDirectory.resolve(id + ".ogg").normalize();
        if (!source.startsWith(soundDirectory)) throw new IOException("invalid sound path");
        Path realDirectory = soundDirectory.toRealPath();
        Path realSource = source.toRealPath();
        if (!realSource.startsWith(realDirectory)) throw new IOException("sound file must be inside " + soundDirectory);
        return realSource;
    }

    private static boolean isValidId(String id) {
        return id != null && id.length() <= 48 && id.matches("[a-z0-9_-]+");
    }

    private static boolean isValidSoundKey(String soundId) {
        return soundId != null && soundId.length() <= 128
                && soundId.matches("[a-z0-9._-]+:[a-z0-9._/-]+");
    }

    private void send(CommandSender sender, String message) {
        if (sender instanceof Player player) {
            player.getScheduler().run(plugin, task -> player.sendMessage(message), () -> {});
        } else {
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> sender.sendMessage(message));
        }
    }
}
