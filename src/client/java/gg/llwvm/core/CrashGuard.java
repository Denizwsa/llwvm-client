package gg.llwvm.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Detects an unclean previous exit and rolls back to a safe state:
 * backs up all configs and disables the module config that was active.
 */
public final class CrashGuard {
    private static final Path DIR = Path.of("llwvm");
    private static final Path MARKER = DIR.resolve("session.json");
    private static final Path CLIENT_FILE = Path.of("Wsa-cfg", "client.json");

    private static boolean recovered;
    private static String recoveryMessage = "";

    private CrashGuard() {}

    public static synchronized void beforeLoad() {
        String previousConfig = null;
        boolean unclean = false;
        if (Files.isRegularFile(MARKER)) {
            try {
                JsonObject root = JsonParser.parseString(Files.readString(MARKER, StandardCharsets.UTF_8)).getAsJsonObject();
                unclean = !root.has("clean") || !root.get("clean").getAsBoolean();
                if (root.has("config")) previousConfig = root.get("config").getAsString();
            } catch (Exception ignored) {
            }
        }

        if (unclean) {
            String config = previousConfig != null && !previousConfig.isBlank()
                    ? previousConfig : readClientConfig();
            recover(config);
        }
        writeMarker(false, readClientConfig());
    }

    public static synchronized void noteConfig(String config) {
        writeMarker(false, config == null || config.isBlank() ? "default" : config);
    }

    public static synchronized void markClean() {
        writeMarker(true, readClientConfig());
    }

    public static synchronized boolean recovered() { return recovered; }
    public static synchronized String recoveryMessage() { return recoveryMessage; }

    private static void writeMarker(boolean clean, String config) {
        try {
            Files.createDirectories(DIR);
            JsonObject root = new JsonObject();
            root.addProperty("clean", clean);
            root.addProperty("config", config == null || config.isBlank() ? "default" : config);
            root.addProperty("updated", System.currentTimeMillis());
            Files.writeString(MARKER, root.toString(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static String readClientConfig() {
        try {
            if (!Files.isRegularFile(CLIENT_FILE)) return "default";
            JsonObject client = JsonParser.parseString(Files.readString(CLIENT_FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            if (client.has("module-config")) return client.get("module-config").getAsString();
        } catch (Exception ignored) {
        }
        return "default";
    }

    private static void recover(String configName) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path backup = DIR.resolve("backups").resolve("crash-" + stamp);
        try {
            Files.createDirectories(backup);
            copyTree(Path.of("Wsa-cfg"), backup.resolve("Wsa-cfg"));
            for (String name : new String[]{"ui.json", "theme.json", "proxies.json", "server_profiles.json", "accounts.json"}) {
                Path source = DIR.resolve(name);
                if (Files.isRegularFile(source)) {
                    Files.copy(source, backup.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Exception ignored) {
        }

        String quarantined = "";
        try {
            String name = configName == null ? "" : configName.trim();
            if (!name.isEmpty() && !name.equalsIgnoreCase("default")) {
                Path moduleFile = Path.of("Wsa-cfg", "module_configs", name + ".json");
                if (Files.isRegularFile(moduleFile)) {
                    Path disabled = moduleFile.resolveSibling(name + ".json.disabled");
                    Files.move(moduleFile, disabled, StandardCopyOption.REPLACE_EXISTING);
                    quarantined = name;
                }
            }
            if (!quarantined.isEmpty()) {
                Path client = Path.of("Wsa-cfg", "client.json");
                if (Files.isRegularFile(client)) {
                    try {
                        JsonObject root = JsonParser.parseString(Files.readString(client, StandardCharsets.UTF_8)).getAsJsonObject();
                        root.addProperty("module-config", "default");
                        Files.writeString(client, root.toString(), StandardCharsets.UTF_8);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }

        recovered = true;
        recoveryMessage = quarantined.isEmpty()
                ? "Unclean exit detected. Configs were backed up."
                : "Unclean exit detected. Configs backed up; '" + quarantined + "' was disabled.";
        NotificationLog.add("Crash Guard", recoveryMessage, false);
    }

    private static void copyTree(Path source, Path target) throws Exception {
        if (!Files.isDirectory(source)) return;
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : walk.sorted(Comparator.naturalOrder()).toList()) {
                Path dest = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) Files.createDirectories(dest);
                else Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
