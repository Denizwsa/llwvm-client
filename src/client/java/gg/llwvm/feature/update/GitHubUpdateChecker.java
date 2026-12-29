package gg.llwvm.feature.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import net.fabricmc.loader.api.FabricLoader;

/** Lightweight, silent GitHub Releases update check for the title screen. */
public final class GitHubUpdateChecker {
    private static final String RELEASES_URL =
            "https://api.github.com/repos/Denizwsa/llwvm-client/releases?per_page=10";
    private static volatile boolean started;
    private static volatile boolean checking;
    private static volatile boolean available;
    private static volatile String latestVersion = "";
    private static volatile String releaseUrl = "";

    private GitHubUpdateChecker() {}

    public static void checkAsync() {
        if (started || checking) return;
        checking = true;
        Thread thread = new Thread(() -> {
            try {
                String current = currentVersion();
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(4))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
                HttpRequest request = HttpRequest.newBuilder(URI.create(RELEASES_URL))
                        .timeout(Duration.ofSeconds(5))
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "LlwvmClient/" + current)
                        .GET()
                        .build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) parse(response.body(), current);
            } catch (Throwable ignored) {
            } finally {
                checking = false;
                started = true;
            }
        }, "llwvm-update-check");
        thread.setDaemon(true);
        thread.start();
    }

    private static void parse(String body, String current) {
        try {
            JsonElement root = JsonParser.parseString(body);
            if (!root.isJsonArray()) return;
            JsonArray releases = root.getAsJsonArray();
            String bestVersion = null;
            String bestUrl = "";
            for (JsonElement element : releases) {
                if (!element.isJsonObject()) continue;
                JsonObject release = element.getAsJsonObject();
                if (release.has("draft") && release.get("draft").getAsBoolean()) continue;
                if (release.has("prerelease") && release.get("prerelease").getAsBoolean()) continue;
                String tag = string(release, "tag_name");
                if (tag.isEmpty()) tag = string(release, "name");
                if (tag.isEmpty()) continue;
                String version = normalize(tag);
                if (version.isEmpty() || !isNewer(version, current)) continue;
                if (bestVersion == null || compareVersions(version, bestVersion) > 0) {
                    bestVersion = version;
                    bestUrl = string(release, "html_url");
                }
            }
            if (bestVersion != null && !bestUrl.isEmpty()) {
                latestVersion = bestVersion;
                releaseUrl = bestUrl;
                available = true;
            }
        } catch (Throwable ignored) {
        }
    }

    private static String string(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) return "";
        try {
            return object.get(key).getAsString().trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String currentVersion() {
        try {
            return FabricLoader.getInstance().getModContainer("llwvm")
                    .map(container -> container.getMetadata().getVersion().getFriendlyString())
                    .orElse("0.1.0");
        } catch (Throwable ignored) {
            return "0.1.0";
        }
    }

    private static String normalize(String tag) {
        String value = tag == null ? "" : tag.trim();
        while (!value.isEmpty() && (value.charAt(0) == 'v' || value.charAt(0) == 'V'))
            value = value.substring(1);
        int cut = value.indexOf('-');
        if (cut > 0) value = value.substring(0, cut);
        cut = value.indexOf('+');
        if (cut > 0) value = value.substring(0, cut);
        return value;
    }

    private static boolean isNewer(String candidate, String current) {
        return compareVersions(candidate, normalize(current)) > 0;
    }

    private static int compareVersions(String first, String second) {
        String[] a = first.split("\\.");
        String[] b = second.split("\\.");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int x = i < a.length ? parsePart(a[i]) : 0;
            int y = i < b.length ? parsePart(b[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int parsePart(String part) {
        if (part == null || part.isEmpty()) return 0;
        int end = 0;
        while (end < part.length() && Character.isDigit(part.charAt(end))) end++;
        if (end == 0) return 0;
        try {
            return Integer.parseInt(part.substring(0, end));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public static boolean hasUpdate() {
        return available;
    }

    public static String latestVersion() {
        return latestVersion;
    }

    public static String releaseUrl() {
        return releaseUrl;
    }
}
