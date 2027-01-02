package gg.llwvm.feature.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.HashSet;
import java.util.Set;

/**
 * Local Sonora CLI bridge used as an offline fallback when the Spotify Web API is
 * rate limited or unavailable. Read-only cache queries only inspect public track data.
 */
final class SonoraCli {
    private static final Path CACHE_DB = Path.of(System.getProperty("user.home"),
            ".cache", "sonora", "cache.sqlite");

    private SonoraCli() {
    }

    private record Proc(int exit, String out) {
        boolean ok() {
            return exit == 0 && out != null && !out.isBlank();
        }
    }

    private static Proc run(String executable, List<String> args, long timeoutMs) {
        List<String> command = new ArrayList<>(args.size() + 1);
        command.add(executable);
        command.addAll(args);
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return new Proc(-1, "");
            }
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return new Proc(process.exitValue(), out);
        } catch (Exception ignored) {
            return new Proc(-1, "");
        } finally {
            if (process != null && process.isAlive())
                process.destroyForcibly();
        }
    }

    private static Proc process(long timeoutMs, String... args) {
        List<String> list = new ArrayList<>(args.length);
        Collections.addAll(list, args);
        return run("sonora", list, timeoutMs);
    }

    private static Proc runJson(String... args) {
        String[] command = new String[args.length + 1];
        command[0] = "--json";
        System.arraycopy(args, 0, command, 1, args.length);
        return process(6000L, command);
    }

    private static boolean runAction(String... args) {
        return process(4000L, args).exit() == 0;
    }

    // ------------------------------------------------------------------ playback controls

    static boolean toggle() {
        return runAction("toggle");
    }

    static boolean next() {
        return runAction("next");
    }

    static boolean previous() {
        return runAction("prev");
    }

    static boolean seekMs(long ms) {
        long seconds = Math.max(0L, ms) / 1000L;
        return runAction("seek", (seconds / 60L) + ":" + (seconds % 60L));
    }

    static boolean volume(int percent) {
        return runAction("volume", String.valueOf(Math.clamp(percent, 0, 100)));
    }

    static boolean shuffle(boolean enabled) {
        return runAction("shuffle", enabled ? "on" : "off");
    }

    static boolean repeat(String state) {
        String value = switch (state == null ? "" : state) {
            case "track", "one" -> "one";
            case "context", "all" -> "all";
            default -> "off";
        };
        return runAction("repeat", value);
    }

    static boolean addToQueue(String link) {
        if (link == null || link.isBlank())
            return false;
        return runAction("add", link);
    }

    static boolean play(List<String> links) {
        if (links == null || links.isEmpty())
            return false;
        List<String> command = new ArrayList<>(links.size() + 1);
        command.add("play");
        for (String link : links) {
            if (link != null && !link.isBlank())
                command.add(link);
        }
        if (command.size() == 1)
            return false;
        return runAction(command.toArray(String[]::new));
    }

    static boolean setLiked(boolean liked) {
        return runAction("like", liked ? "on" : "off");
    }

    // ------------------------------------------------------------------ search

    static SpotifyService.SearchResults search(String query) {
        if (query == null || query.isBlank())
            return null;
        Proc proc = runJson("search", "-n", "20", query);
        if (proc.exit() != 0 || proc.out().isBlank())
            return searchCache(query);
        try {
            JsonElement parsed = JsonParser.parseString(proc.out());
            if (!parsed.isJsonArray())
                return null;
            List<SpotifyService.Track> tracks = new ArrayList<>();
            List<SpotifyService.Playlist> playlists = new ArrayList<>();
            List<SpotifyService.Album> albums = new ArrayList<>();
            List<SpotifyService.Artist> artists = new ArrayList<>();
            for (JsonElement element : parsed.getAsJsonArray()) {
                if (!element.isJsonObject())
                    continue;
                JsonObject hit = element.getAsJsonObject();
                String kind = string(hit, "kind");
                String id = string(hit, "id");
                String title = string(hit, "title");
                if (id.isBlank() || title.isBlank())
                    continue;
                String by = string(hit, "by");
                switch (kind) {
                    case "song" -> {
                        long durationMs = hit.has("duration") && hit.get("duration").isJsonPrimitive()
                                ? hit.get("duration").getAsLong() * 1000L : 0L;
                        tracks.add(new SpotifyService.Track(id, "spotify:track:" + id,
                                title, by, "", "", durationMs));
                    }
                    case "playlist" -> playlists.add(new SpotifyService.Playlist(id,
                            "spotify:playlist:" + id, title, "", by, 0, ""));
                    case "album" -> albums.add(new SpotifyService.Album(id,
                            "spotify:album:" + id, title, by, "", ""));
                    case "artist" -> artists.add(new SpotifyService.Artist(id,
                            "spotify:artist:" + id, title, ""));
                    default -> {
                    }
                }
            }
            return new SpotifyService.SearchResults(query, tracks, playlists, albums, artists);
        } catch (Exception ignored) {
            return searchCache(query);
        }
    }

    private static SpotifyService.SearchResults searchCache(String query) {
        if (query == null || query.isBlank())
            return null;
        String needle = query.toLowerCase(Locale.ROOT).trim();
        List<SpotifyService.Track> tracks = new ArrayList<>();
        Set<String> seenTracks = new HashSet<>();
        List<SpotifyService.Playlist> playlists = new ArrayList<>();
        List<SpotifyService.Album> albums = new ArrayList<>();
        List<SpotifyService.Artist> artists = new ArrayList<>();

        List<SpotifyService.Track> liked = likedTracks();
        if (liked != null) {
            for (SpotifyService.Track track : liked) {
                if (tracks.size() >= 30)
                    break;
                if (!seenTracks.add(track.id()))
                    continue;
                if (matchesQuery(needle, track.title(), track.artists(), track.album()))
                    tracks.add(track);
            }
        }
        for (String raw : sqliteRows("SELECT value FROM snapshots WHERE key LIKE 'spotify/playlist-pages/%';")) {
            if (tracks.size() >= 30)
                break;
            try {
                JsonObject page = JsonParser.parseString(raw).getAsJsonObject();
                for (JsonElement element : array(page, "tracks")) {
                    if (tracks.size() >= 30)
                        break;
                    if (!element.isJsonObject())
                        continue;
                    SpotifyService.Track track = parseSnapshotTrack(element.getAsJsonObject());
                    if (track == null || !seenTracks.add(track.id()))
                        continue;
                    if (matchesQuery(needle, track.title(), track.artists(), track.album()))
                        tracks.add(track);
                }
            } catch (Exception ignored) {
            }
        }
        List<SpotifyService.Playlist> localPlaylists = playlists();
        if (localPlaylists != null) {
            for (SpotifyService.Playlist playlist : localPlaylists) {
                if (playlists.size() >= 20)
                    break;
                if (matchesQuery(needle, playlist.name(), playlist.owner()))
                    playlists.add(playlist);
            }
        }
        JsonObject albumSnapshot = snapshot("spotify/albums");
        if (albumSnapshot != null) {
            for (JsonElement element : array(albumSnapshot, "rows")) {
                if (albums.size() >= 20)
                    break;
                if (!element.isJsonObject())
                    continue;
                JsonObject row = element.getAsJsonObject();
                String id = string(row, "id");
                String name = string(row, "name");
                String by = string(row, "artists");
                if (id.isBlank() || name.isBlank() || !matchesQuery(needle, name, by))
                    continue;
                String image = string(row, "cover_large");
                if (image.isBlank())
                    image = string(row, "cover");
                albums.add(new SpotifyService.Album(id, "spotify:album:" + id, name, by,
                        image, string(row, "release_date")));
            }
        }
        JsonObject artistSnapshot = snapshot("spotify/artists");
        if (artistSnapshot != null) {
            for (JsonElement element : array(artistSnapshot, "rows")) {
                if (artists.size() >= 20)
                    break;
                if (!element.isJsonObject())
                    continue;
                JsonObject row = element.getAsJsonObject();
                String id = string(row, "id");
                String name = string(row, "name");
                if (id.isBlank() || name.isBlank() || !matchesQuery(needle, name))
                    continue;
                artists.add(new SpotifyService.Artist(id, "spotify:artist:" + id, name,
                        string(row, "cover")));
            }
        }
        if (tracks.isEmpty() && playlists.isEmpty() && albums.isEmpty() && artists.isEmpty())
            return null;
        return new SpotifyService.SearchResults(query, tracks, playlists, albums, artists);
    }

    private static boolean matchesQuery(String needle, String... fields) {
        if (needle == null || needle.isEmpty())
            return false;
        for (String field : fields) {
            if (field != null && field.toLowerCase(Locale.ROOT).contains(needle))
                return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ lyrics

    static SpotifyService.NowPlaying current() {
        Proc proc = runJson("current");
        if (proc.exit() != 0 || proc.out().isBlank())
            return null;
        try {
            JsonObject root = JsonParser.parseString(proc.out()).getAsJsonObject();
            return parseCurrent(root);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static SpotifyService.NowPlaying parseCurrent(JsonObject root) {
        if (!root.has("track") || !root.get("track").isJsonObject())
            return null;
        JsonObject track = root.getAsJsonObject("track");
        String id = string(track, "id");
        String title = string(track, "title");
        if (id.isBlank() || title.isBlank())
            return null;
        String artists = joinStrings(track.get("artists"));
        String album = string(track, "album");
        String cover = string(track, "cover");
        long durationMs = longValue(track, "duration") * 1000L;
        long positionMs = Math.max(0L, longValue(root, "position"));
        String state = string(root, "state");
        boolean playing = "playing".equals(state);
        int volume = (int) Math.clamp(longValue(root, "volume"), -1L, 100L);
        boolean shuffle = bool(root, "shuffle");
        String repeat = switch (string(root, "repeat")) {
            case "all" -> "context";
            case "one", "track" -> "track";
            default -> "off";
        };
        return new SpotifyService.NowPlaying(id, title, artists, album, cover, durationMs,
                Math.max(0L, Math.min(positionMs, durationMs > 0L ? durationMs : positionMs)),
                playing, System.nanoTime(), "", shuffle, repeat, volume);
    }

    static LyricsPayload lyrics() {
        Proc proc = runJson("lyrics");
        if (proc.exit() != 0 || proc.out().isBlank())
            return null;
        try {
            JsonObject root = JsonParser.parseString(proc.out()).getAsJsonObject();
            String state = string(root, "state");
            if (!"ready".equals(state))
                return null;
            boolean instrumental = bool(root, "instrumental");
            boolean synced = bool(root, "synced");
            List<LyricsService.Line> lines = new ArrayList<>();
            if (root.has("lines") && root.get("lines").isJsonArray()) {
                for (JsonElement element : root.getAsJsonArray("lines")) {
                    if (!element.isJsonObject())
                        continue;
                    JsonObject line = element.getAsJsonObject();
                    String text = string(line, "text");
                    if (text.isBlank())
                        continue;
                    long start = longValue(line, "start_ms");
                    lines.add(new LyricsService.Line(synced ? start : -1L, text));
                }
            }
            if (lines.isEmpty() && !instrumental)
                return null;
            if (instrumental)
                lines.add(new LyricsService.Line(0L, "Instrumental"));
            return new LyricsPayload(synced, List.copyOf(lines));
        } catch (Exception ignored) {
            return null;
        }
    }

    record LyricsPayload(boolean synced, List<LyricsService.Line> lines) {
    }

    /** Reads Sonora's on-disk lyrics cache without needing the Sonora process running. */
    static LyricsPayload cachedLyrics(String trackId) {
        if (trackId == null || trackId.isBlank())
            return null;
        String value = sqliteValue("SELECT value FROM lyrics WHERE key='spotify:"
                + trackId.replace("'", "''") + ":lyrics' LIMIT 1;");
        if (value == null)
            return null;
        try {
            JsonObject root = JsonParser.parseString(value).getAsJsonObject();
            List<LyricsService.Line> synced = null;
            List<LyricsService.Line> plain = null;
            boolean instrumental = false;
            for (JsonElement hitElement : array(root, "hits")) {
                if (!hitElement.isJsonObject())
                    continue;
                JsonObject hit = hitElement.getAsJsonObject();
                if (!hit.has("lyrics") || !hit.get("lyrics").isJsonObject())
                    continue;
                JsonObject lyrics = hit.getAsJsonObject("lyrics");
                if (synced == null && lyrics.has("Synced") && lyrics.get("Synced").isJsonObject()) {
                    List<LyricsService.Line> parsed = parseCachedSynced(lyrics.getAsJsonObject("Synced"));
                    if (!parsed.isEmpty())
                        synced = parsed;
                }
                if (plain == null && lyrics.has("Plain") && lyrics.get("Plain").isJsonObject()) {
                    List<LyricsService.Line> parsed = parseCachedPlain(lyrics.getAsJsonObject("Plain"));
                    if (!parsed.isEmpty())
                        plain = parsed;
                }
                if (lyrics.has("Instrumental"))
                    instrumental = true;
            }
            if (synced != null)
                return new LyricsPayload(true, List.copyOf(synced));
            if (plain != null)
                return new LyricsPayload(false, List.copyOf(plain));
            if (instrumental)
                return new LyricsPayload(true, List.of(new LyricsService.Line(0L, "Instrumental")));
        } catch (Exception ignored) {
        }
        return null;
    }

    private static List<LyricsService.Line> parseCachedSynced(JsonObject synced) {
        List<LyricsService.Line> lines = new ArrayList<>();
        for (JsonElement element : array(synced, "lines")) {
            if (!element.isJsonObject())
                continue;
            JsonObject line = element.getAsJsonObject();
            String text = string(line, "text");
            if (text.isBlank())
                continue;
            long timeMs = 0L;
            if (line.has("start_ms") && line.get("start_ms").isJsonPrimitive()) {
                timeMs = line.get("start_ms").getAsLong();
            } else if (line.has("start") && line.get("start").isJsonObject()) {
                JsonObject start = line.getAsJsonObject("start");
                timeMs = longValue(start, "secs") * 1000L + longValue(start, "nanos") / 1_000_000L;
            }
            lines.add(new LyricsService.Line(timeMs, text));
        }
        lines.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
        return lines;
    }

    private static List<LyricsService.Line> parseCachedPlain(JsonObject plain) {
        List<LyricsService.Line> lines = new ArrayList<>();
        String text = string(plain, "text");
        for (String raw : text.split("\\r?\\n")) {
            String trimmed = raw.trim();
            if (!trimmed.isEmpty())
                lines.add(new LyricsService.Line(-1L, trimmed));
        }
        return lines;
    }

    // ------------------------------------------------------------------ library cache

    private static Proc sqlite(String sql) {
        if (!Files.isRegularFile(CACHE_DB))
            return new Proc(-1, "");
        return run("sqlite3", List.of("-readonly", CACHE_DB.toString(), sql), 2500L);
    }

    private static String sqliteValue(String sql) {
        Proc proc = sqlite(sql);
        if (proc.exit() != 0 || proc.out().isBlank())
            return null;
        return proc.out();
    }

    private static List<String> sqliteRows(String sql) {
        Proc proc = sqlite(sql);
        if (proc.exit() != 0 || proc.out().isBlank())
            return List.of();
        List<String> rows = new ArrayList<>();
        for (String line : proc.out().split("\\r?\\n")) {
            if (!line.isBlank())
                rows.add(line);
        }
        return rows;
    }

    private static JsonObject snapshot(String key) {
        String value = sqliteValue("SELECT value FROM snapshots WHERE key='"
                + key.replace("'", "''") + "' LIMIT 1;");
        if (value == null)
            return null;
        try {
            JsonElement parsed = JsonParser.parseString(value);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    static List<SpotifyService.Playlist> playlists() {
        JsonObject snapshot = snapshot("spotify/playlists");
        if (snapshot != null) {
            List<SpotifyService.Playlist> result = new ArrayList<>();
            for (JsonElement element : array(snapshot, "rows")) {
                if (!element.isJsonObject())
                    continue;
                JsonObject row = element.getAsJsonObject();
                String id = string(row, "id");
                if (id.isBlank())
                    continue;
                String cover = string(row, "cover");
                result.add(new SpotifyService.Playlist(id, "spotify:playlist:" + id,
                        string(row, "name"), "", string(row, "owner"),
                        (int) longValue(row, "track_count"), cover));
            }
            return result;
        }
        Proc proc = runJson("playlist", "list");
        if (proc.exit() != 0 || proc.out().isBlank())
            return null;
        try {
            JsonElement parsed = JsonParser.parseString(proc.out());
            if (!parsed.isJsonArray())
                return null;
            List<SpotifyService.Playlist> result = new ArrayList<>();
            for (JsonElement element : parsed.getAsJsonArray()) {
                if (!element.isJsonObject())
                    continue;
                JsonObject row = element.getAsJsonObject();
                String id = string(row, "id");
                if (id.isBlank())
                    continue;
                result.add(new SpotifyService.Playlist(id, "spotify:playlist:" + id,
                        string(row, "name"), "", "", 0, ""));
            }
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    static List<SpotifyService.Track> likedTracks() {
        JsonObject snapshot = snapshot("spotify/songs");
        if (snapshot == null)
            return null;
        List<SpotifyService.Track> result = new ArrayList<>();
        for (JsonElement element : array(snapshot, "rows")) {
            if (!element.isJsonObject())
                continue;
            SpotifyService.Track track = parseSnapshotTrack(element.getAsJsonObject());
            if (track != null)
                result.add(track);
        }
        return result;
    }

    static List<SpotifyService.Track> recentTracks() {
        Proc proc = runJson("queue");
        if (proc.exit() != 0 || proc.out().isBlank())
            return null;
        try {
            JsonElement parsed = JsonParser.parseString(proc.out());
            if (!parsed.isJsonObject())
                return null;
            JsonObject root = parsed.getAsJsonObject();
            List<SpotifyService.Track> result = new ArrayList<>();
            if (root.has("previous") && root.get("previous").isJsonArray()) {
                JsonArray previous = root.getAsJsonArray("previous");
                for (int i = previous.size() - 1; i >= 0; i--) {
                    JsonElement element = previous.get(i);
                    if (!element.isJsonObject())
                        continue;
                    SpotifyService.Track track = parseSnapshotTrack(
                            element.getAsJsonObject());
                    if (track != null)
                        result.add(track);
                    if (result.size() >= 30)
                        break;
                }
            }
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static SpotifyService.Track parseSnapshotTrack(JsonObject row) {
        String id = string(row, "id");
        String name = string(row, "name");
        if (name.isBlank())
            name = string(row, "title");
        if (id.isBlank() || name.isBlank())
            return null;
        String artists = row.has("artists") && row.get("artists").isJsonPrimitive()
                ? row.get("artists").getAsString() : joinStrings(row.get("artists"));
        String album = string(row, "album");
        String cover = string(row, "cover");
        long durationMs;
        JsonElement duration = row.get("duration");
        if (duration != null && duration.isJsonObject()) {
            JsonObject d = duration.getAsJsonObject();
            durationMs = longValue(d, "secs") * 1000L + longValue(d, "nanos") / 1_000_000L;
        } else {
            durationMs = longValue(row, "duration") * 1000L;
            if (durationMs > 10_000_000L)
                durationMs /= 1000L;
        }
        return new SpotifyService.Track(id, "spotify:track:" + id, name, artists, album,
                cover, durationMs);
    }

    static SpotifyService.Detail playlistDetail(String id) {
        if (id == null || id.isBlank())
            return null;
        JsonObject page = snapshot("spotify/playlist-pages/" + id);
        if (page != null) {
            JsonObject playlist = page.has("playlist") && page.get("playlist").isJsonObject()
                    ? page.getAsJsonObject("playlist") : null;
            String name = playlist == null ? "" : string(playlist, "name");
            String owner = playlist == null ? "" : string(playlist, "owner");
            String image = playlist == null ? "" : string(playlist, "cover");
            List<SpotifyService.Track> tracks = new ArrayList<>();
            for (JsonElement element : array(page, "tracks")) {
                if (!element.isJsonObject())
                    continue;
                SpotifyService.Track track = parseSnapshotTrack(element.getAsJsonObject());
                if (track != null)
                    tracks.add(track);
            }
            if (image.isBlank()) {
                for (SpotifyService.Track track : tracks) {
                    if (!track.imageUrl().isBlank()) {
                        image = track.imageUrl();
                        break;
                    }
                }
            }
            return new SpotifyService.Detail("playlist", id, name.isBlank() ? "Playlist" : name,
                    owner, image, "spotify:playlist:" + id, List.copyOf(tracks));
        }
        List<SpotifyService.Playlist> list = playlists();
        if (list != null) {
            for (SpotifyService.Playlist playlist : list) {
                if (playlist.id().equals(id))
                    return new SpotifyService.Detail("playlist", id, playlist.name(),
                            playlist.owner(), playlist.imageUrl(), playlist.uri(), List.of());
            }
        }
        return null;
    }

    static SpotifyService.Detail albumDetail(String id) {
        if (id == null || id.isBlank())
            return null;
        JsonObject snapshot = snapshot("spotify/albums");
        if (snapshot == null)
            return null;
        for (JsonElement element : array(snapshot, "rows")) {
            if (!element.isJsonObject())
                continue;
            JsonObject row = element.getAsJsonObject();
            if (!string(row, "id").equals(id))
                continue;
            String image = string(row, "cover_large");
            if (image.isBlank())
                image = string(row, "cover");
            return new SpotifyService.Detail("album", id, string(row, "name"),
                    string(row, "artists"), image, "spotify:album:" + id, List.of());
        }
        return null;
    }

    static SpotifyService.Detail artistDetail(String id) {
        if (id == null || id.isBlank())
            return null;
        JsonObject snapshot = snapshot("spotify/artists");
        if (snapshot == null)
            return null;
        for (JsonElement element : array(snapshot, "rows")) {
            if (!element.isJsonObject())
                continue;
            JsonObject row = element.getAsJsonObject();
            if (!string(row, "id").equals(id))
                continue;
            String name = string(row, "name");
            SpotifyService.SearchResults found = search(name);
            if (found == null)
                found = searchCache(name);
            List<SpotifyService.Track> tracks = found == null ? List.of() : found.tracks();
            return new SpotifyService.Detail("artist", id, name, "Top tracks",
                    string(row, "cover"), "", tracks);
        }
        return null;
    }

    static String link(String uri) {
        if (uri == null || uri.isBlank())
            return "";
        if (uri.startsWith("http://") || uri.startsWith("https://"))
            return uri;
        String[] parts = uri.split(":");
        if (parts.length == 3 && "spotify".equals(parts[0]) && !parts[2].isBlank())
            return "https://open.spotify.com/" + parts[1] + "/" + parts[2];
        return uri;
    }

    private static List<String> links(List<String> uris, int start) {
        List<String> out = new ArrayList<>();
        if (uris == null)
            return out;
        for (int i = Math.max(0, start); i < uris.size(); i++) {
            String link = link(uris.get(i));
            if (!link.isBlank())
                out.add(link);
        }
        return out;
    }

    static List<String> linksFrom(List<String> uris, int start) {
        return links(uris, start);
    }

    // ------------------------------------------------------------------ json helpers

    private static List<JsonElement> array(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonArray())
            return List.of();
        JsonArray array = object.getAsJsonArray(key);
        List<JsonElement> out = new ArrayList<>(array.size());
        for (JsonElement element : array)
            out.add(element);
        return out;
    }

    private static String joinStrings(JsonElement element) {
        if (element == null || element.isJsonNull())
            return "";
        if (element.isJsonPrimitive())
            return element.getAsString();
        if (!element.isJsonArray())
            return "";
        StringBuilder joined = new StringBuilder();
        for (JsonElement part : element.getAsJsonArray()) {
            if (!part.isJsonPrimitive())
                continue;
            if (!joined.isEmpty())
                joined.append(", ");
            joined.append(part.getAsString());
        }
        return joined.toString();
    }

    private static String string(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull())
            return "";
        try {
            JsonElement value = object.get(key);
            return value.isJsonPrimitive() ? value.getAsString() : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static long longValue(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull())
            return 0L;
        try {
            JsonElement value = object.get(key);
            return value.isJsonPrimitive() ? value.getAsLong() : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static boolean bool(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull())
            return false;
        try {
            JsonElement value = object.get(key);
            return value.isJsonPrimitive() && value.getAsBoolean();
        } catch (Exception ignored) {
            return false;
        }
    }
}
