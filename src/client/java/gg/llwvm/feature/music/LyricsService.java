package gg.llwvm.feature.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Synced lyrics fetched from LRCLIB (free, no API key). Fetches happen
 * off-thread; the render thread only reads the cached snapshot.
 */
public final class LyricsService {
    public record Line(long timeMs, String text) {
    }

    public record Lyrics(String key, boolean synced, List<Line> lines) {
        public int indexAt(long positionMs) {
            if (lines.isEmpty())
                return -1;
            if (!synced) {
                return positionMs <= 0 ? -1 : 0;
            }
            int lo = 0;
            int hi = lines.size() - 1;
            int best = -1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                if (lines.get(mid).timeMs() <= positionMs) {
                    best = mid;
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            return best;
        }
    }

    private static final String USER_AGENT = "LlwvmClient/1.0 (https://github.com/Denizwsa/llwvm-client)";
    private static final Pattern LRC_TAG = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final Object LOCK = new Object();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final ExecutorService IO = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "llwvm-lyrics");
        t.setDaemon(true);
        return t;
    });

    private static final Map<String, Lyrics> CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Lyrics> eldest) {
            return size() > 32;
        }
    };
    private static final Set<String> PENDING = new HashSet<>();
    private static final long RETRY_DELAY_NANOS = 15_000_000_000L;
    private static final Map<String, Long> ATTEMPTED = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > 64;
        }
    };
    private static String currentKey = "";
    private static Lyrics current;
    private static boolean loading;

    private LyricsService() {
    }

    public static Lyrics current() {
        synchronized (LOCK) {
            return current;
        }
    }

    public static boolean loading() {
        synchronized (LOCK) {
            return loading;
        }
    }

    public static String currentKey() {
        synchronized (LOCK) {
            return currentKey;
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            currentKey = "";
            current = null;
            loading = false;
        }
    }

    public static void request(String key, String title, String artist, String album, long durationMs) {
        if (key == null || key.isBlank() || title == null || title.isBlank()) {
            clear();
            return;
        }
        boolean startFetch = false;
        long now = System.nanoTime();
        synchronized (LOCK) {
            if (!key.equals(currentKey)) {
                currentKey = key;
                current = CACHE.get(key);
                Long nextRetry = ATTEMPTED.get(key);
                loading = current == null && (nextRetry == null || now >= nextRetry);
            }
            Long nextRetry = ATTEMPTED.get(key);
            if (current == null && (nextRetry == null || now >= nextRetry)
                    && !PENDING.contains(key)) {
                PENDING.add(key);
                loading = true;
                startFetch = true;
            }
        }
        if (!startFetch)
            return;
        final String safeTitle = title;
        final String safeArtist = artist == null ? "" : artist;
        final String safeAlbum = album == null ? "" : album;
        IO.execute(() -> fetch(key, safeTitle, safeArtist, safeAlbum, durationMs));
    }

    private static void fetch(String key, String title, String artist, String album, long durationMs) {
        Lyrics result = null;
        try {
            result = fetchSonora(key, title, artist);
            if (result == null) {
                String primaryArtist = primaryArtist(artist);
                result = fetchExact(key, title, artist, album, durationMs);
                if (result == null && !primaryArtist.equals(artist))
                    result = fetchExact(key, title, primaryArtist, album, durationMs);
                if (result == null)
                    result = fetchSearch(key, title, artist, durationMs);
                if (result == null && !primaryArtist.equals(artist))
                    result = fetchSearch(key, title, primaryArtist, durationMs);
            }
        } catch (Exception ignored) {
        }
        synchronized (LOCK) {
            PENDING.remove(key);
            if (result != null) {
                ATTEMPTED.remove(key);
                CACHE.put(key, result);
            } else {
                ATTEMPTED.put(key, System.nanoTime() + RETRY_DELAY_NANOS);
            }
            if (key.equals(currentKey)) {
                current = result;
                loading = false;
            }
        }
    }

    /** Uses Sonora's lyrics, including its on-disk cache when Sonora is not running. */
    private static Lyrics fetchSonora(String key, String title, String artist) {
        if (key == null || !key.startsWith("spotify:"))
            return null;
        int idEnd = key.indexOf(':', 8);
        String trackId = idEnd > 8 ? key.substring(8, idEnd) : "";
        SonoraCli.LyricsPayload payload = null;
        SpotifyService.NowPlaying current = SonoraCli.current();
        if (current != null) {
            boolean sameId = !trackId.isBlank() && trackId.equals(current.id());
            boolean sameTitle = normalize(title).equals(normalize(current.title()))
                    && (artist == null || artist.isBlank()
                    || normalize(artist).contains(normalize(primaryArtist(current.artists())))
                    || normalize(current.artists()).contains(normalize(primaryArtist(artist))));
            if (sameId || sameTitle)
                payload = SonoraCli.lyrics();
        }
        if ((payload == null || payload.lines().isEmpty()) && !trackId.isBlank())
            payload = SonoraCli.cachedLyrics(trackId);
        if (payload == null || payload.lines().isEmpty())
            return null;
        return new Lyrics(key, payload.synced(), payload.lines());
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\s+", " ").trim();
    }

    private static Lyrics fetchExact(String key, String title, String artist, String album, long durationMs)
            throws Exception {
        StringBuilder url = new StringBuilder("https://lrclib.net/api/get?");
        url.append("artist_name=").append(enc(artist));
        url.append("&track_name=").append(enc(stripTitle(title)));
        if (album != null && !album.isBlank())
            url.append("&album_name=").append(enc(album));
        if (durationMs > 0)
            url.append("&duration=").append(Math.round(durationMs / 1000.0));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url.toString()))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200)
            return null;
        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
        return parseRecord(json, key, title, artist);
    }

    private static Lyrics fetchSearch(String key, String title, String artist, long durationMs) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        "https://lrclib.net/api/search?track_name=" + enc(stripTitle(title))
                                + "&artist_name=" + enc(artist)))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200)
            return null;
        JsonArray array = JsonParser.parseString(response.body()).getAsJsonArray();
        JsonObject best = null;
        double bestScore = Double.MAX_VALUE;
        double targetSeconds = durationMs > 0 ? durationMs / 1000.0 : -1;
        for (JsonElement element : array) {
            if (!element.isJsonObject())
                continue;
            JsonObject candidate = element.getAsJsonObject();
            String synced = string(candidate, "syncedLyrics");
            String plain = string(candidate, "plainLyrics");
            if (synced.isBlank() && plain.isBlank())
                continue;
            double duration = candidate.has("duration") && !candidate.get("duration").isJsonNull()
                    ? candidate.get("duration").getAsDouble() : -1;
            double score = 0;
            if (!synced.isBlank())
                score -= 50;
            if (targetSeconds > 0 && duration > 0)
                score += Math.abs(duration - targetSeconds);
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        if (best == null)
            return null;
        return parseRecord(best, key, title, artist);
    }

    private static Lyrics parseRecord(JsonObject json, String key, String title, String artist) {
        // key is the caller's requested track key so stale async results stay comparable
        String synced = string(json, "syncedLyrics");
        boolean instrumental = json.has("instrumental") && !json.get("instrumental").isJsonNull()
                && json.get("instrumental").getAsBoolean();
        if (instrumental) {
            List<Line> lines = new ArrayList<>();
            lines.add(new Line(0L, "Instrumental"));
            return new Lyrics(key == null ? cacheKey(title, artist, json) : key, true, lines);
        }
        if (!synced.isBlank()) {
            List<Line> lines = parseLrc(synced);
            if (!lines.isEmpty())
                return new Lyrics(key == null ? cacheKey(title, artist, json) : key, true, lines);
        }
        String plain = string(json, "plainLyrics");
        if (!plain.isBlank()) {
            List<Line> lines = new ArrayList<>();
            for (String line : plain.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty())
                    lines.add(new Line(-1L, trimmed));
            }
            if (!lines.isEmpty())
                return new Lyrics(key == null ? cacheKey(title, artist, json) : key, false, lines);
        }
        return null;
    }

    private static String cacheKey(String title, String artist, JsonObject json) {
        return title + "|" + artist + "|" + string(json, "albumName");
    }

    public static List<Line> parseLrc(String raw) {
        List<Line> parsed = new ArrayList<>();
        if (raw == null)
            return parsed;
        for (String rawLine : raw.split("\\r?\\n")) {
            Matcher matcher = LRC_TAG.matcher(rawLine);
            List<Long> times = new ArrayList<>();
            int end = 0;
            while (matcher.find()) {
                long minutes = parseLong(matcher.group(1));
                long seconds = parseLong(matcher.group(2));
                String fraction = matcher.group(3);
                long millis = 0L;
                if (fraction != null && !fraction.isEmpty()) {
                    if (fraction.length() == 1)
                        millis = parseLong(fraction) * 100L;
                    else if (fraction.length() == 2)
                        millis = parseLong(fraction) * 10L;
                    else
                        millis = parseLong(fraction);
                }
                times.add(minutes * 60_000L + seconds * 1000L + millis);
                end = matcher.end();
            }
            if (times.isEmpty())
                continue;
            String text = rawLine.substring(Math.min(end, rawLine.length()))
                    .replaceAll("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>", "")
                    .trim();
            if (text.isEmpty())
                continue;
            for (long time : times)
                parsed.add(new Line(time, text));
        }
        parsed.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
        // Some LRC files repeat the same timestamp; keep a stable dedupe.
        List<Line> result = new ArrayList<>(parsed.size());
        for (Line line : parsed) {
            if (!result.isEmpty() && result.get(result.size() - 1).timeMs() == line.timeMs()
                    && result.get(result.size() - 1).text().equals(line.text()))
                continue;
            result.add(line);
        }
        return result;
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String primaryArtist(String artist) {
        if (artist == null)
            return "";
        int comma = artist.indexOf(',');
        if (comma < 0)
            return artist.trim();
        return artist.substring(0, comma).trim();
    }

    private static String stripTitle(String title) {
        if (title == null)
            return "";
        // Remove common "(feat. ...)" / "- Remastered" suffixes for lookup.
        String cleaned = title.replaceAll("(?i)\\s*[\\(\\[].*?(feat|ft|remaster|version|edit|mix).*?[\\)\\]]", "");
        int dash = cleaned.indexOf(" - ");
        if (dash > 2)
            cleaned = cleaned.substring(0, dash);
        return cleaned.trim();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String string(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull())
            return "";
        try {
            return obj.get(key).getAsString();
        } catch (Exception ignored) {
            return "";
        }
    }
}
