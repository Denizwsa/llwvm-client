package gg.llwvm.feature.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.llwvm.util.browser.BrowserUtil;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Spotify Web API integration using Authorization Code with PKCE.
 * Uses only JDK {@link HttpClient} and Gson (no extra dependencies).
 * Connects with the public librespot client ID so a single Connect press opens
 * the browser login and returns to the game; tokens are stored locally in
 * {@code llwvm/spotify.json} and never logged.
 */
public final class SpotifyService {
    public enum Status { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

    public record NowPlaying(String id, String title, String artists, String album,
                             String imageUrl, long durationMs, long progressMs,
                             boolean playing, long fetchedAtNanos,
                             String contextUri, boolean shuffle, String repeatState,
                             int volumePercent) {
        public NowPlaying(String id, String title, String artists, String album,
                          String imageUrl, long durationMs, long progressMs,
                          boolean playing, long fetchedAtNanos) {
            this(id, title, artists, album, imageUrl, durationMs, progressMs, playing,
                    fetchedAtNanos, "", false, "off", -1);
        }

        public boolean hasArt() {
            return imageUrl != null && !imageUrl.isBlank();
        }
    }

    public record Track(String id, String uri, String title, String artists, String album,
                        String imageUrl, long durationMs) {
    }

    public record Playlist(String id, String uri, String name, String description,
                           String owner, int trackCount, String imageUrl) {
    }

    public record Album(String id, String uri, String name, String artists,
                        String imageUrl, String releaseDate) {
    }

    public record Artist(String id, String uri, String name, String imageUrl) {
    }

    public record Profile(String id, String name, String imageUrl) {
    }
    public record Device(String id, String name, boolean active) {
    }

    public record SearchResults(String query, List<Track> tracks, List<Playlist> playlists,
                                List<Album> albums, List<Artist> artists) {
    }

    public record Detail(String kind, String id, String title, String subtitle,
                         String imageUrl, String contextUri, List<Track> tracks) {
    }

    // Public librespot desktop client ID; its registered loopback redirect is
    // http://127.0.0.1:8898/login. PKCE protects the flow, no secret is shipped.
    public static final String PUBLIC_CLIENT_ID = "65b708073fc0480ea92a077233ca87bd";
    public static final int REDIRECT_PORT = 8898;
    public static final String REDIRECT_URI = "http://127.0.0.1:" + REDIRECT_PORT + "/login";
    private static final String SCOPES = "user-read-playback-state user-modify-playback-state"
            + " user-read-currently-playing user-read-private user-read-recently-played"
            + " user-library-read user-library-modify playlist-read-private"
            + " playlist-read-collaborative user-follow-read";
    private static final Path CONFIG_FILE = Path.of("llwvm", "spotify.json");

    private static final Object LOCK = new Object();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final ExecutorService IO = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "llwvm-spotify-io");
        t.setDaemon(true);
        return t;
    });
    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "llwvm-spotify");
        t.setDaemon(true);
        return t;
    });

    private static boolean loaded;
    private static Status status = Status.DISCONNECTED;
    private static String clientId = PUBLIC_CLIENT_ID;
    private static String accessToken = "";
    private static String refreshToken = "";
    private static long expiresAtMs;
    private static String errorMessage = "";
    private static NowPlaying nowPlaying;
    private static volatile NowPlaying mprisNowPlaying;
    private static volatile String mprisService = "";
    private static volatile String mprisLastKey = "";
    private static volatile boolean mprisLastPlaying;
    private static volatile String artworkUrl = "";
    private static volatile byte[] artworkBytes;
    private static final AtomicLong ARTWORK_GENERATION = new AtomicLong();
    private static final Map<String, byte[]> IMAGE_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> IMAGE_IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Set<String> IMAGE_FAILED = ConcurrentHashMap.newKeySet();

    private static volatile Profile profile;
    private static final List<Playlist> playlists = new ArrayList<>();
    private static volatile boolean playlistsLoading;
    private static volatile String playlistsError = "";
    private static final List<Track> recentTracks = new ArrayList<>();
    private static volatile boolean recentLoading;
    private static final List<Track> likedTracks = new ArrayList<>();
    private static final Set<String> likedIds = ConcurrentHashMap.newKeySet();
    private static final List<Device> deviceList = new ArrayList<>();
    private static volatile String selectedDeviceId = "";
    private static volatile long devicesFetchedAtMs;
    private static volatile boolean devicesLoading;
    private static volatile int volumePercent = -1;
    private static volatile int likedTotal;
    private static volatile boolean likedLoading;
    private static volatile boolean libraryStarted;
    private static volatile SearchResults searchResults;
    private static volatile String searchQuery = "";
    private static volatile boolean searchLoading;
    private static volatile String searchError = "";
    private static long searchGeneration;
    private static volatile Detail detail;
    private static volatile boolean detailLoading;
    private static volatile String detailError = "";
    private static long detailGeneration;

    private static ServerSocket callbackServer;
    private static volatile String pendingState = "";
    private static ScheduledFuture<?> pollFuture;
    private static volatile boolean pollQueued;
    private static long authGeneration;
    private static volatile long rateLimitedUntilMs;
    private static volatile long rateLimitBackoffSeconds;
    private static volatile int lastRefreshStatus;
    private static volatile String failedArtworkUrl = "";

    private SpotifyService() {
    }

    // ------------------------------------------------------------------ public API

    public static Status status() {
        ensureLoaded();
        synchronized (LOCK) {
            return status;
        }
    }

    public static boolean connected() {
        return status() == Status.CONNECTED;
    }

    public static String clientId() {
        return PUBLIC_CLIENT_ID;
    }

    public static String errorMessage() {
        ensureLoaded();
        synchronized (LOCK) {
            return errorMessage == null ? "" : errorMessage;
        }
    }

    public static String redirectUri() {
        return REDIRECT_URI;
    }

    public static NowPlaying nowPlaying() {
        ensureLoaded();
        synchronized (LOCK) {
            if (status == Status.CONNECTED && mprisNowPlaying != null)
                return mprisNowPlaying;
            return nowPlaying;
        }
    }

    public static boolean hasTrack() {
        return nowPlaying() != null;
    }

    public static long positionMs() {
        NowPlaying current = nowPlaying();
        if (current == null)
            return 0L;
        long elapsed = current.playing()
                ? Math.max(0L, (System.nanoTime() - current.fetchedAtNanos()) / 1_000_000L)
                : 0L;
        long pos = current.progressMs() + elapsed;
        if (current.durationMs() > 0L)
            pos = Math.min(pos, current.durationMs());
        return Math.max(0L, pos);
    }

    public static String artworkUrl() {
        ensureLoaded();
        NowPlaying current = nowPlaying();
        if (current == null || !current.hasArt())
            return "";
        return current.imageUrl();
    }

    /** Downloads album art off-thread when the current track changes. */
    public static byte[] artworkBytes() {
        ensureLoaded();
        return artworkBytes;
    }

    public static void refreshArtwork() {
        NowPlaying current = nowPlaying();
        if (current == null || !current.hasArt()) {
            artworkUrl = "";
            artworkBytes = null;
            ARTWORK_GENERATION.incrementAndGet();
            return;
        }
        String url = current.imageUrl();
        if (url.equals(artworkUrl) && artworkBytes != null)
            return;
        if (url.equals(artworkUrl) && ARTWORK_GENERATION.get() != 0)
            return;
        if (url.equals(failedArtworkUrl))
            return;
        long generation = ARTWORK_GENERATION.incrementAndGet();
        artworkUrl = url;
        artworkBytes = null;
        IO.execute(() -> downloadArtwork(url, generation));
    }

    public static void connect() {
        ensureLoaded();
        long generation;
        synchronized (LOCK) {
            if (status == Status.CONNECTED || status == Status.CONNECTING)
                return;
            clientId = PUBLIC_CLIENT_ID;
            errorMessage = "";
            status = Status.CONNECTING;
            cancelPollLocked();
            generation = ++authGeneration;
        }
        final long authGen = generation;
        IO.execute(() -> beginAuth(authGen));
    }

    public static void disconnect() {
        ensureLoaded();
        synchronized (LOCK) {
            authGeneration++;
            status = Status.DISCONNECTED;
            accessToken = "";
            refreshToken = "";
            expiresAtMs = 0L;
            nowPlaying = null;
            mprisNowPlaying = null;
            mprisLastKey = "";
            mprisLastPlaying = false;
            errorMessage = "";
            pendingState = "";
            rateLimitedUntilMs = 0L;
            rateLimitBackoffSeconds = 0L;
            selectedDeviceId = "";
            volumePercent = -1;
            devicesFetchedAtMs = 0L;
            devicesLoading = false;
            cancelPollLocked();
            persistLocked();
            clearLibraryLocked();
        }
        closeCallbackServer();
        clearArtwork();
    }

    public static void togglePlayback() {
        NowPlaying current = nowPlaying();
        if (!connected())
            return;
        boolean shouldPause = current != null && current.playing();
        boolean nextPlaying = !shouldPause;
        String endpoint = shouldPause ? "pause" : "play";
        long pos = positionMs();
        optimistic(c -> withState(c, pos, nextPlaying, null, null, null));
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify playback control failed", "PUT",
                    "https://api.spotify.com/v1/me/player/" + endpoint, null, null, nextPlaying);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(450L);
            } else if (SonoraCli.toggle()) {
                clearCommandError();
                queuePoll(250L);
            } else {
                queuePoll(1500L);
            }
        });
    }

    public static void next() {
        if (!connected())
            return;
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify skip failed", "POST",
                    "https://api.spotify.com/v1/me/player/next", "", null, false);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(700L);
            } else if (SonoraCli.next()) {
                clearCommandError();
                queuePoll(250L);
            }
        });
    }

    public static void previous() {
        if (!connected())
            return;
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify previous failed", "POST",
                    "https://api.spotify.com/v1/me/player/previous", "", null, false);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(700L);
            } else if (SonoraCli.previous()) {
                clearCommandError();
                queuePoll(250L);
            }
        });
    }

    public static void seekMs(long ms) {
        if (!connected())
            return;
        long target = Math.max(0L, ms);
        optimistic(c -> withState(c,
                c.durationMs() > 0 ? Math.min(target, c.durationMs()) : target,
                null, null, null, null));
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify seek failed", "PUT",
                    "https://api.spotify.com/v1/me/player/seek?position_ms=" + target,
                    null, null, false);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(900L);
            } else if (SonoraCli.seekMs(target)) {
                clearCommandError();
                queuePoll(300L);
            } else {
                queuePoll(1500L);
            }
        });
    }

    // ------------------------------------------------------------------ library & browsing
    public static Profile profile() {
        ensureLoaded();
        return profile;
    }

    public static List<Playlist> playlists() {
        ensureLoaded();
        synchronized (LOCK) {
            return List.copyOf(playlists);
        }
    }

    public static boolean playlistsLoading() {
        return playlistsLoading;
    }

    public static String playlistsError() {
        return playlistsError;
    }

    public static List<Track> recentTracks() {
        ensureLoaded();
        synchronized (LOCK) {
            return List.copyOf(recentTracks);
        }
    }

    public static boolean recentLoading() {
        return recentLoading;
    }

    public static List<Track> likedTracks() {
        ensureLoaded();
        synchronized (LOCK) {
            return List.copyOf(likedTracks);
        }
    }

    public static int likedTotal() {
        return likedTotal;
    }

    public static boolean likedLoading() {
        return likedLoading;
    }

    public static boolean isLiked(String trackId) {
        if (trackId == null || trackId.isBlank())
            return false;
        return likedIds.contains(trackId);
    }

    public static SearchResults searchResults() {
        return searchResults;
    }

    public static String searchQuery() {
        return searchQuery;
    }

    public static boolean searchLoading() {
        return searchLoading;
    }

    public static String searchError() {
        return searchError;
    }

    public static Detail detail() {
        return detail;
    }

    public static boolean detailLoading() {
        return detailLoading;
    }

    public static String detailError() {
        return detailError;
    }

    public static List<Device> devices() {
        synchronized (LOCK) {
            return List.copyOf(deviceList);
        }
    }
    public static Device activeDevice() {
        synchronized (LOCK) {
            for (Device device : deviceList) {
                if (!selectedDeviceId.isBlank() && device.id().equals(selectedDeviceId))
                    return device;
            }
            for (Device device : deviceList) {
                if (device.active())
                    return device;
            }
            return deviceList.isEmpty() ? null : deviceList.getFirst();
        }
    }
    public static String deviceLabel() {
        Device device = activeDevice();
        return device == null ? "No device" : device.name();
    }
    public static void ensureDevicesLoaded() {
        if (!connected() || devicesLoading)
            return;
        if (!deviceList.isEmpty() && System.currentTimeMillis() - devicesFetchedAtMs < 15_000L)
            return;
        if (System.currentTimeMillis() - devicesFetchedAtMs < 5_000L)
            return;
        loadDevices();
    }
    /** Cycles through available Spotify Connect devices and transfers playback there. */
    public static void cycleDevice() {
        if (!connected())
            return;
        synchronized (LOCK) {
            if (deviceList.isEmpty()) {
                loadDevices();
                return;
            }
            int current = 0;
            Device active = activeDeviceLocked();
            if (active != null) {
                for (int i = 0; i < deviceList.size(); i++) {
                    if (deviceList.get(i).id().equals(active.id())) {
                        current = i;
                        break;
                    }
                }
            }
            Device next = deviceList.get((current + 1) % deviceList.size());
            selectedDeviceId = next.id();
        }
        transferPlayback(selectedDeviceId, nowPlaying() != null && nowPlaying().playing());
    }
    public static void selectDevice(String deviceId) {
        if (!connected() || deviceId == null || deviceId.isBlank())
            return;
        synchronized (LOCK) {
            selectedDeviceId = deviceId;
        }
        transferPlayback(deviceId, nowPlaying() != null && nowPlaying().playing());
    }
    public static int volumePercent() {
        synchronized (LOCK) {
            return volumePercent;
        }
    }
    /** Local optimistic update while dragging the volume slider; sends nothing. */
    public static void previewVolume(int percent) {
        int volume = Math.clamp(percent, 0, 100);
        synchronized (LOCK) {
            volumePercent = volume;
        }
        optimistic(c -> withState(c, c.progressMs(), null, null, null, volume));
    }
    private static Device activeDeviceLocked() {
        for (Device device : deviceList) {
            if (!selectedDeviceId.isBlank() && device.id().equals(selectedDeviceId))
                return device;
        }
        for (Device device : deviceList) {
            if (device.active())
                return device;
        }
        return deviceList.isEmpty() ? null : deviceList.getFirst();
    }

    /** Loads the user profile, playlists, liked songs and recently played once. */
    public static void loadLibrary() {
        ensureLoaded();
        if (!connected())
            return;
        if (libraryStarted)
            return;
        libraryStarted = true;
        refreshProfile();
        refreshPlaylists();
        refreshLiked();
        refreshRecent();
        loadDevices();
    }

    public static void refreshLibrary() {
        if (!connected())
            return;
        libraryStarted = true;
        refreshProfile();
        refreshPlaylists();
        refreshLiked();
        refreshRecent();
        loadDevices();
    }

    public static void refreshProfile() {
        if (!connected())
            return;
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/me");
            if (response.code() != 200)
                return;
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                profile = new Profile(string(json, "id"), string(json, "display_name"),
                        largestImage(json));
            } catch (Exception ignored) {
            }
        });
    }

    public static void refreshPlaylists() {
        if (!connected())
            return;
        playlistsLoading = true;
        playlistsError = "";
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/me/playlists?limit=50");
            if (response.code() != 200) {
                List<Playlist> local = SonoraCli.playlists();
                if (local != null) {
                    synchronized (LOCK) {
                        playlists.clear();
                        playlists.addAll(local);
                    }
                    playlistsError = "";
                    playlistsLoading = false;
                    return;
                }
                playlistsLoading = false;
                playlistsError = apiError(response, "Could not load playlists");
                return;
            }
            List<Playlist> next = new ArrayList<>();
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                for (JsonElement element : array(json, "items")) {
                    if (!element.isJsonObject())
                        continue;
                    JsonObject item = element.getAsJsonObject();
                    String id = string(item, "id");
                    int count = 0;
                    if (item.has("tracks") && item.get("tracks").isJsonObject()) {
                        JsonObject tracks = item.getAsJsonObject("tracks");
                        if (tracks.has("total") && !tracks.get("total").isJsonNull())
                            count = tracks.get("total").getAsInt();
                    }
                    next.add(new Playlist(id, string(item, "uri"), string(item, "name"),
                            string(item, "description"), ownerName(item), count, largestImage(item)));
                }
            } catch (Exception error) {
                playlistsError = "Could not parse playlists";
            }
            synchronized (LOCK) {
                playlists.clear();
                playlists.addAll(next);
            }
            playlistsLoading = false;
        });
    }

    public static void refreshLiked() {
        if (!connected())
            return;
        likedLoading = true;
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/me/tracks?limit=100");
            if (response.code() != 200) {
                List<Track> local = SonoraCli.likedTracks();
                if (local != null) {
                    synchronized (LOCK) {
                        likedTracks.clear();
                        likedTracks.addAll(local);
                        likedIds.clear();
                        for (Track track : local)
                            likedIds.add(track.id());
                    }
                    likedTotal = local.size();
                    likedLoading = false;
                    return;
                }
                likedLoading = false;
                return;
            }
            List<Track> next = new ArrayList<>();
            int total = 0;
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                if (json.has("total") && !json.get("total").isJsonNull())
                    total = json.get("total").getAsInt();
                for (JsonElement element : array(json, "items")) {
                    if (!element.isJsonObject())
                        continue;
                    JsonObject item = element.getAsJsonObject();
                    if (item.has("track") && item.get("track").isJsonObject()) {
                        Track track = parseTrack(item.getAsJsonObject("track"));
                        if (track != null)
                            next.add(track);
                    }
                }
            } catch (Exception ignored) {
            }
            synchronized (LOCK) {
                likedTracks.clear();
                likedTracks.addAll(next);
                likedIds.clear();
                for (Track track : next)
                    likedIds.add(track.id());
            }
            likedTotal = Math.max(total, next.size());
            likedLoading = false;
        });
    }

    public static void refreshRecent() {
        if (!connected())
            return;
        recentLoading = true;
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/me/player/recently-played?limit=30");
            if (response.code() != 200) {
                List<Track> local = SonoraCli.recentTracks();
                if (local != null) {
                    synchronized (LOCK) {
                        recentTracks.clear();
                        recentTracks.addAll(local);
                    }
                    recentLoading = false;
                    return;
                }
                recentLoading = false;
                return;
            }
            List<Track> next = new ArrayList<>();
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                for (JsonElement element : array(json, "items")) {
                    if (!element.isJsonObject())
                        continue;
                    JsonObject item = element.getAsJsonObject();
                    if (item.has("track") && item.get("track").isJsonObject()) {
                        Track track = parseTrack(item.getAsJsonObject("track"));
                        if (track != null)
                            next.add(track);
                    }
                }
            } catch (Exception ignored) {
            }
            synchronized (LOCK) {
                recentTracks.clear();
                recentTracks.addAll(next);
            }
            recentLoading = false;
        });
    }

    public static void search(String rawQuery) {
        ensureLoaded();
        String query = rawQuery == null ? "" : rawQuery.trim();
        long generation;
        synchronized (LOCK) {
            generation = ++searchGeneration;
            searchQuery = query;
            if (!connected() || query.isEmpty()) {
                searchLoading = false;
                searchError = "";
                searchResults = null;
                return;
            }
            searchLoading = true;
            searchError = "";
        }
        final long gen = generation;
        IO.execute(() -> {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            ApiResponse response = apiGet("https://api.spotify.com/v1/search?q=" + encoded
                    + "&type=track,playlist,album,artist&limit=20");
            if (gen != searchGeneration)
                return;
            if (response.code() != 200) {
                SearchResults local = SonoraCli.search(query);
                if (gen != searchGeneration)
                    return;
                if (local != null) {
                    searchResults = local;
                    searchLoading = false;
                    searchError = "";
                    return;
                }
                searchLoading = false;
                searchError = apiError(response, "Search failed");
                return;
            }
            SearchResults results;
            try {
                JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
                List<Track> tracks = parseTracks(root, "tracks");
                List<Playlist> playlistList = new ArrayList<>();
                List<Album> albums = new ArrayList<>();
                List<Artist> artists = new ArrayList<>();
                if (root.has("playlists") && root.get("playlists").isJsonObject()) {
                    for (JsonElement element : array(root.getAsJsonObject("playlists"), "items")) {
                        if (element.isJsonObject())
                            playlistList.add(parsePlaylist(element.getAsJsonObject()));
                    }
                }
                if (root.has("albums") && root.get("albums").isJsonObject()) {
                    for (JsonElement element : array(root.getAsJsonObject("albums"), "items")) {
                        if (element.isJsonObject())
                            albums.add(parseAlbum(element.getAsJsonObject()));
                    }
                }
                if (root.has("artists") && root.get("artists").isJsonObject()) {
                    for (JsonElement element : array(root.getAsJsonObject("artists"), "items")) {
                        if (element.isJsonObject()) {
                            JsonObject item = element.getAsJsonObject();
                            artists.add(new Artist(string(item, "id"), string(item, "uri"),
                                    string(item, "name"), largestImage(item)));
                        }
                    }
                }
                results = new SearchResults(query, tracks, playlistList, albums, artists);
            } catch (Exception error) {
                searchLoading = false;
                searchError = "Search failed";
                return;
            }
            searchResults = results;
            searchLoading = false;
        });
    }

    public static void clearSearch() {
        synchronized (LOCK) {
            searchGeneration++;
            searchQuery = "";
            searchResults = null;
            searchLoading = false;
            searchError = "";
        }
    }

    public static void openPlaylist(String playlistId) {
        if (playlistId == null || playlistId.isBlank())
            return;
        long generation;
        synchronized (LOCK) {
            generation = ++detailGeneration;
            detailLoading = true;
            detailError = "";
            detail = new Detail("playlist", playlistId, "Loading...", "", "", "", List.of());
        }
        final long gen = generation;
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/playlists/" + playlistId);
            if (gen != detailGeneration)
                return;
            if (response.code() != 200) {
                Detail local = SonoraCli.playlistDetail(playlistId);
                if (gen != detailGeneration)
                    return;
                if (local != null) {
                    detail = local;
                    detailError = "";
                    detailLoading = false;
                    return;
                }
                detailLoading = false;
                detailError = apiError(response, "Could not load playlist");
                return;
            }
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                List<Track> tracks = new ArrayList<>();
                if (json.has("tracks") && json.get("tracks").isJsonObject()) {
                    for (JsonElement element : array(json.getAsJsonObject("tracks"), "items")) {
                        if (!element.isJsonObject())
                            continue;
                        JsonObject item = element.getAsJsonObject();
                        if (item.has("track") && item.get("track").isJsonObject()) {
                            Track track = parseTrack(item.getAsJsonObject("track"));
                            if (track != null)
                                tracks.add(track);
                        }
                    }
                }
                String image = largestImage(json);
                if (image.isBlank()) {
                    for (Track track : tracks) {
                        if (!track.imageUrl().isBlank()) {
                            image = track.imageUrl();
                            break;
                        }
                    }
                }
                detail = new Detail("playlist", playlistId, string(json, "name"),
                        string(json, "description"), image, string(json, "uri"), List.copyOf(tracks));
            } catch (Exception error) {
                detailError = "Could not parse playlist";
            }
            detailLoading = false;
        });
    }

    public static void openAlbum(String albumId) {
        if (albumId == null || albumId.isBlank())
            return;
        long generation;
        synchronized (LOCK) {
            generation = ++detailGeneration;
            detailLoading = true;
            detailError = "";
            detail = new Detail("album", albumId, "Loading...", "", "", "", List.of());
        }
        final long gen = generation;
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/albums/" + albumId + "?limit=50");
            if (gen != detailGeneration)
                return;
            if (response.code() != 200) {
                Detail local = SonoraCli.albumDetail(albumId);
                if (gen != detailGeneration)
                    return;
                if (local != null) {
                    detail = local;
                    detailError = "";
                    detailLoading = false;
                    return;
                }
                detailLoading = false;
                detailError = apiError(response, "Could not load album");
                return;
            }
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                String image = largestImage(json);
                String artists = artistsText(json);
                String albumName = string(json, "name");
                List<Track> tracks = new ArrayList<>();
                if (json.has("tracks") && json.get("tracks").isJsonObject()) {
                    for (JsonElement element : array(json.getAsJsonObject("tracks"), "items")) {
                        if (!element.isJsonObject())
                            continue;
                        JsonObject item = element.getAsJsonObject();
                        String id = string(item, "id");
                        tracks.add(new Track(id, string(item, "uri"), string(item, "name"),
                                artists, albumName, image,
                                item.has("duration_ms") ? item.get("duration_ms").getAsLong() : 0L));
                    }
                }
                detail = new Detail("album", albumId, albumName, artists, image,
                        string(json, "uri"), List.copyOf(tracks));
            } catch (Exception error) {
                detailError = "Could not parse album";
            }
            detailLoading = false;
        });
    }

    public static void openArtist(String artistId) {
        if (artistId == null || artistId.isBlank())
            return;
        long generation;
        synchronized (LOCK) {
            generation = ++detailGeneration;
            detailLoading = true;
            detailError = "";
            detail = new Detail("artist", artistId, "Loading...", "", "", "", List.of());
        }
        final long gen = generation;
        IO.execute(() -> {
            ApiResponse response = apiGet("https://api.spotify.com/v1/artists/" + artistId);
            if (gen != detailGeneration)
                return;
            if (response.code() != 200) {
                Detail local = SonoraCli.artistDetail(artistId);
                if (gen != detailGeneration)
                    return;
                if (local != null) {
                    detail = local;
                    detailError = "";
                    detailLoading = false;
                    return;
                }
                detailLoading = false;
                detailError = apiError(response, "Could not load artist");
                return;
            }
            String name = "";
            String image = "";
            try {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                name = string(json, "name");
                image = largestImage(json);
            } catch (Exception ignored) {
            }
            ApiResponse top = apiGet("https://api.spotify.com/v1/artists/" + artistId
                    + "/top-tracks?market=from_token");
            List<Track> tracks = List.of();
            if (top.code() == 200) {
                try {
                    JsonObject json = JsonParser.parseString(top.body()).getAsJsonObject();
                    List<Track> parsed = new ArrayList<>();
                    for (JsonElement element : array(json, "tracks")) {
                        if (!element.isJsonObject())
                            continue;
                        Track track = parseTrack(element.getAsJsonObject());
                        if (track != null)
                            parsed.add(track);
                    }
                    tracks = List.copyOf(parsed);
                } catch (Exception ignored) {
                }
            }
            if (gen != detailGeneration)
                return;
            detail = new Detail("artist", artistId, name, "Top tracks", image, "", tracks);
            detailLoading = false;
        });
    }

    public static void clearDetail() {
        synchronized (LOCK) {
            detailGeneration++;
            detail = null;
            detailLoading = false;
            detailError = "";
        }
    }

    // ------------------------------------------------------------------ playback actions
    public static void playContext(String contextUri) {
        if (!connected() || contextUri == null || contextUri.isBlank())
            return;
        IO.execute(() -> {
            boolean ok = sendPlay("{\"context_uri\":\"" + escape(contextUri) + "\"}");
            if (!ok && SonoraCli.play(List.of(SonoraCli.link(contextUri))))
                ok = true;
            if (ok) {
                clearCommandError();
                queuePoll(300L);
            }
        });
    }

    public static void playContextAt(String contextUri, String offsetUri) {
        if (!connected() || contextUri == null || contextUri.isBlank())
            return;
        String body = "{\"context_uri\":\"" + escape(contextUri) + "\"";
        if (offsetUri != null && !offsetUri.isBlank())
            body += ",\"offset\":{\"uri\":\"" + escape(offsetUri) + "\"}";
        String payload = body + "}";
        String fallbackUri = offsetUri != null && !offsetUri.isBlank() ? offsetUri : contextUri;
        IO.execute(() -> {
            boolean ok = sendPlay(payload);
            if (!ok && SonoraCli.play(List.of(SonoraCli.link(fallbackUri))))
                ok = true;
            if (ok) {
                clearCommandError();
                queuePoll(300L);
            }
        });
    }

    public static void playUris(List<String> uris, int startIndex, String contextUri) {
        if (!connected())
            return;
        if (uris == null || uris.isEmpty()) {
            playContext(contextUri);
            return;
        }
        int offset = Math.clamp(startIndex, 0, uris.size() - 1);
        StringBuilder body = new StringBuilder("{\"uris\":[");
        boolean first = true;
        for (String uri : uris) {
            if (uri == null || uri.isBlank())
                continue;
            if (!first)
                body.append(',');
            first = false;
            body.append('"').append(escape(uri)).append('"');
        }
        body.append("],\"offset\":{\"position\":").append(offset).append("}}");
        List<String> fallback = SonoraCli.linksFrom(uris, offset);
        IO.execute(() -> {
            boolean ok = sendPlay(body.toString());
            if (!ok && SonoraCli.play(fallback))
                ok = true;
            if (ok) {
                clearCommandError();
                queuePoll(300L);
            }
        });
    }

    private static boolean sendPlay(String jsonBody) {
        ApiResponse response = runPlayerCommand("Spotify play failed", "PUT",
                "https://api.spotify.com/v1/me/player/play", jsonBody, "application/json", true);
        if (commandSucceeded(response.code())) {
            clearCommandError();
            queuePoll(700L);
            return true;
        }
        return false;
    }

    public static void setShuffle(boolean enabled) {
        if (!connected())
            return;
        optimistic(c -> withState(c, positionMs(), null, enabled, null, null));
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify shuffle failed", "PUT",
                    "https://api.spotify.com/v1/me/player/shuffle?state=" + enabled, null, null, false);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(700L);
            } else if (SonoraCli.shuffle(enabled)) {
                clearCommandError();
                queuePoll(300L);
            }
        });
    }

    public static void setRepeat(String state) {
        if (!connected())
            return;
        String repeat = state == null || state.isBlank() ? "off" : state;
        if (!repeat.equals("track") && !repeat.equals("context"))
            repeat = "off";
        final String chosen = repeat;
        optimistic(c -> withState(c, positionMs(), null, null, chosen, null));
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify repeat failed", "PUT",
                    "https://api.spotify.com/v1/me/player/repeat?state=" + chosen, null, null, false);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(700L);
            } else if (SonoraCli.repeat(chosen)) {
                clearCommandError();
                queuePoll(300L);
            }
        });
    }

    public static void setVolume(int percent) {
        if (!connected())
            return;
        int volume = Math.clamp(percent, 0, 100);
        previewVolume(volume);
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify volume failed", "PUT",
                    "https://api.spotify.com/v1/me/player/volume?volume_percent=" + volume,
                    null, null, false);
            if (commandSucceeded(response.code())) {
                clearCommandError();
            } else if (SonoraCli.volume(volume)) {
                clearCommandError();
            }
        });
    }

    public static void addToQueue(String trackUri) {
        if (!connected() || trackUri == null || trackUri.isBlank())
            return;
        IO.execute(() -> {
            ApiResponse response = runPlayerCommand("Spotify queue failed", "POST",
                    "https://api.spotify.com/v1/me/player/queue?uri="
                            + URLEncoder.encode(trackUri, StandardCharsets.UTF_8), null, null, false);
            if (!commandSucceeded(response.code()) && SonoraCli.addToQueue(SonoraCli.link(trackUri)))
                clearCommandError();
        });
    }

    public static void toggleLiked(String trackId) {
        if (!connected() || trackId == null || trackId.isBlank())
            return;
        boolean nowLiked = !likedIds.contains(trackId);
        if (nowLiked)
            likedIds.add(trackId);
        else
            likedIds.remove(trackId);
        IO.execute(() -> {
            ApiResponse response = apiRequest(
                    nowLiked ? "PUT" : "DELETE",
                    "https://api.spotify.com/v1/me/tracks?ids="
                            + URLEncoder.encode(trackId, StandardCharsets.UTF_8),
                    null, null, 0);
            if (response.code() >= 200 && response.code() < 300) {
                refreshLiked();
            } else {
                NowPlaying current = nowPlaying();
                if (current != null && trackId.equals(current.id()) && SonoraCli.setLiked(nowLiked))
                    return;
                if (nowLiked)
                    likedIds.remove(trackId);
                else
                    likedIds.add(trackId);
            }
        });
    }

    public static void loadDevices() {
        if (!connected() || devicesLoading)
            return;
        devicesLoading = true;
        devicesFetchedAtMs = System.currentTimeMillis();
        IO.execute(() -> {
            try {
                ApiResponse response = apiGet("https://api.spotify.com/v1/me/player/devices");
                if (response.code() != 200) {
                    if (mprisNowPlaying != null || SonoraCli.current() != null) {
                        synchronized (LOCK) {
                            deviceList.clear();
                            deviceList.add(new Device("sonora", "Sonora", true));
                            selectedDeviceId = "sonora";
                        }
                        clearCommandError();
                        devicesFetchedAtMs = System.currentTimeMillis();
                    } else if (response.code() > 0) {
                        setError(apiFailure("Spotify devices failed", response.code()));
                    }
                    return;
                }
                applyDevices(response.body());
                devicesFetchedAtMs = System.currentTimeMillis();
            } finally {
                devicesLoading = false;
            }
        });
    }

    public static void transferPlayback(String deviceId, boolean play) {
        if (!connected() || deviceId == null || deviceId.isBlank())
            return;
        synchronized (LOCK) {
            selectedDeviceId = deviceId;
        }
        if ("sonora".equals(deviceId)) {
            clearCommandError();
            queuePoll(250L);
            return;
        }
        String body = "{\"device_ids\":[\"" + escape(deviceId) + "\"],\"play\":" + play + "}";
        IO.execute(() -> {
            ApiResponse response = apiRequest("PUT", "https://api.spotify.com/v1/me/player",
                    body, "application/json", 0);
            if (commandSucceeded(response.code())) {
                clearCommandError();
                queuePoll(900L);
            } else if (mprisNowPlaying != null) {
                clearCommandError();
                queuePoll(300L);
            } else {
                reportCommandError("Spotify device transfer failed", response.code());
            }
        });
    }

    private static void applyDevices(String body) {
        List<Device> next = new ArrayList<>();
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            for (JsonElement element : array(json, "devices")) {
                if (!element.isJsonObject())
                    continue;
                JsonObject device = element.getAsJsonObject();
                String id = string(device, "id");
                if (id.isBlank())
                    continue;
                String name = string(device, "name");
                boolean active = device.has("is_active") && device.get("is_active").getAsBoolean();
                next.add(new Device(id, name.isBlank() ? "Device" : name, active));
            }
        } catch (Exception ignored) {
        }
        synchronized (LOCK) {
            deviceList.clear();
            deviceList.addAll(next);
            boolean selectedValid = false;
            if (!selectedDeviceId.isBlank()) {
                for (Device device : next) {
                    if (device.id().equals(selectedDeviceId)) {
                        selectedValid = true;
                        break;
                    }
                }
            }
            if (!selectedValid) {
                selectedDeviceId = "";
                for (Device device : next) {
                    if (device.active()) {
                        selectedDeviceId = device.id();
                        break;
                    }
                }
                if (selectedDeviceId.isBlank() && !next.isEmpty())
                    selectedDeviceId = next.getFirst().id();
            }
        }
    }

    private static void fetchDevicesNow() {
        ApiResponse response = apiGet("https://api.spotify.com/v1/me/player/devices");
        if (response.code() != 200)
            return;
        applyDevices(response.body());
        devicesFetchedAtMs = System.currentTimeMillis();
    }

    /** Transfers playback to the preferred/active device when a command reports 404. */
    private static boolean prepareDeviceForCommand(boolean activatePlayback) {
        fetchDevicesNow();
        Device device;
        synchronized (LOCK) {
            device = activeDeviceLocked();
        }
        if (device == null) {
            setError("No Spotify device found. Open Spotify on a phone or computer, then try again.");
            return false;
        }
        boolean keepPlaying = activatePlayback || (nowPlaying() != null && nowPlaying().playing());
        ApiResponse transfer = apiRequest("PUT", "https://api.spotify.com/v1/me/player",
                "{\"device_ids\":[\"" + escape(device.id()) + "\"],\"play\":" + keepPlaying + "}",
                "application/json", 0);
        if (!commandSucceeded(transfer.code())) {
            reportCommandError("Spotify device transfer failed", transfer.code());
            return false;
        }
        try {
            Thread.sleep(350L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        queuePoll(900L);
        return true;
    }

    private static ApiResponse runPlayerCommand(String label, String method, String url, String body,
                                                String contentType, boolean activatePlayback) {
        ApiResponse response = apiRequest(method, url, body, contentType, 0);
        if (response.code() == 404) {
            if (!prepareDeviceForCommand(activatePlayback))
                return response;
            response = apiRequest(method, url, body, contentType, 0);
        }
        if (commandSucceeded(response.code()))
            clearCommandError();
        else if (response.code() > 0)
            reportCommandError(label, response.code());
        return response;
    }

    private static boolean commandSucceeded(int code) {
        return code >= 200 && code < 300;
    }

    private static NowPlaying withState(NowPlaying c, long progressMs, Boolean playing,
                                        Boolean shuffle, String repeat, Integer volume) {
        return new NowPlaying(c.id(), c.title(), c.artists(), c.album(), c.imageUrl(),
                c.durationMs(), progressMs, playing == null ? c.playing() : playing,
                System.nanoTime(), c.contextUri(),
                shuffle == null ? c.shuffle() : shuffle,
                repeat == null ? c.repeatState() : repeat,
                volume == null ? c.volumePercent() : volume);
    }

    private static void optimistic(java.util.function.UnaryOperator<NowPlaying> update) {
        synchronized (LOCK) {
            if (nowPlaying != null)
                nowPlaying = update.apply(nowPlaying);
            if (mprisNowPlaying != null)
                mprisNowPlaying = update.apply(mprisNowPlaying);
        }
    }

    private static void clearCommandError() {
        synchronized (LOCK) {
            if (status == Status.CONNECTED)
                errorMessage = "";
        }
    }

    private static void reportCommandError(String label, int code) {
        if (code == 429)
            setError("Spotify rate limited, wait a moment");
        else if (code == 403)
            setError("Spotify Premium is required to control playback");
        else if (code == 404)
            setError("No active Spotify device. Open Spotify on a phone or computer.");
        else if (code > 0)
            setError(label + " (" + code + ")");
    }

    // ------------------------------------------------------------------ images
    /** Cached image bytes; triggers an off-thread download on first request. */
    public static byte[] imageBytes(String url) {
        if (url == null || url.isBlank())
            return null;
        byte[] cached = IMAGE_CACHE.get(url);
        if (cached != null)
            return cached;
        if (IMAGE_FAILED.contains(url) || IMAGE_IN_FLIGHT.contains(url))
            return null;
        if (IMAGE_IN_FLIGHT.add(url)) {
            IO.execute(() -> {
                try {
                    HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(12))
                            .header("User-Agent", "LlwvmClient/1.0")
                            .GET()
                            .build();
                    HttpResponse<byte[]> response = HTTP.send(request,
                            HttpResponse.BodyHandlers.ofByteArray());
                    byte[] body = response.body();
                    if (response.statusCode() == 200 && body != null && body.length > 0
                            && body.length < 8 * 1024 * 1024) {
                        if (IMAGE_CACHE.size() > 160)
                            IMAGE_CACHE.clear();
                        IMAGE_CACHE.put(url, body);
                    } else {
                        IMAGE_FAILED.add(url);
                    }
                } catch (Exception ignored) {
                    IMAGE_FAILED.add(url);
                } finally {
                    IMAGE_IN_FLIGHT.remove(url);
                }
            });
        }
        return null;
    }

    // ------------------------------------------------------------------ JSON parsing helpers
    private static List<Track> parseTracks(JsonObject root, String key) {
        List<Track> tracks = new ArrayList<>();
        if (root == null || !root.has(key) || !root.get(key).isJsonObject())
            return tracks;
        for (JsonElement element : array(root.getAsJsonObject(key), "items")) {
            if (!element.isJsonObject())
                continue;
            Track track = parseTrack(element.getAsJsonObject());
            if (track != null)
                tracks.add(track);
        }
        return tracks;
    }

    private static Track parseTrack(JsonObject item) {
        if (item == null)
            return null;
        String id = string(item, "id");
        String uri = string(item, "uri");
        String title = string(item, "name");
        if (title.isBlank() && uri.isBlank())
            return null;
        String album = "";
        String image = "";
        if (item.has("album") && item.get("album").isJsonObject()) {
            JsonObject albumObj = item.getAsJsonObject("album");
            album = string(albumObj, "name");
            image = largestImage(albumObj);
        }
        long duration = 0L;
        if (item.has("duration_ms") && !item.get("duration_ms").isJsonNull()) {
            try {
                duration = item.get("duration_ms").getAsLong();
            } catch (Exception ignored) {
            }
        }
        return new Track(id, uri, title, artistsText(item), album, image, duration);
    }

    private static Playlist parsePlaylist(JsonObject item) {
        int count = 0;
        if (item.has("tracks") && item.get("tracks").isJsonObject()) {
            JsonObject tracks = item.getAsJsonObject("tracks");
            if (tracks.has("total") && !tracks.get("total").isJsonNull())
                count = tracks.get("total").getAsInt();
        }
        return new Playlist(string(item, "id"), string(item, "uri"), string(item, "name"),
                string(item, "description"), ownerName(item), count, largestImage(item));
    }

    private static Album parseAlbum(JsonObject item) {
        return new Album(string(item, "id"), string(item, "uri"), string(item, "name"),
                artistsText(item), largestImage(item), string(item, "release_date"));
    }

    private static String ownerName(JsonObject item) {
        if (item == null || !item.has("owner") || !item.get("owner").isJsonObject())
            return "";
        return string(item.getAsJsonObject("owner"), "display_name");
    }

    private static String artistsText(JsonObject item) {
        if (item == null || !item.has("artists") || !item.get("artists").isJsonArray())
            return "";
        StringBuilder out = new StringBuilder();
        for (JsonElement element : item.getAsJsonArray("artists")) {
            if (!element.isJsonObject())
                continue;
            String name = string(element.getAsJsonObject(), "name");
            if (name.isBlank())
                continue;
            if (out.length() > 0)
                out.append(", ");
            out.append(name);
        }
        return out.toString();
    }

    private static String largestImage(JsonObject item) {
        if (item == null || !item.has("images") || !item.get("images").isJsonArray())
            return "";
        String best = "";
        int bestWidth = -1;
        for (JsonElement element : item.getAsJsonArray("images")) {
            if (!element.isJsonObject())
                continue;
            JsonObject image = element.getAsJsonObject();
            String url = string(image, "url");
            if (url.isBlank())
                continue;
            int width = 0;
            try {
                if (image.has("width") && !image.get("width").isJsonNull())
                    width = image.get("width").getAsInt();
            } catch (Exception ignored) {
            }
            if (width > bestWidth) {
                bestWidth = width;
                best = url;
            }
        }
        return best;
    }

    private static JsonArray array(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray())
            return new JsonArray();
        return obj.getAsJsonArray(key);
    }

    private static String apiError(ApiResponse response, String fallback) {
        if (response != null && response.code() == 429)
            return "Spotify rate limited, try again shortly";
        if (response != null && (response.code() == 401 || response.code() == 403))
            return "Spotify session needs reconnect or scope approval";
        return fallback;
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static void clearLibraryLocked() {
        profile = null;
        playlists.clear();
        playlistsLoading = false;
        playlistsError = "";
        recentTracks.clear();
        recentLoading = false;
        likedTracks.clear();
        likedTotal = 0;
        likedLoading = false;
        likedIds.clear();
        libraryStarted = false;
        searchGeneration++;
        searchResults = null;
        searchQuery = "";
        searchLoading = false;
        searchError = "";
        detailGeneration++;
        detail = null;
        detailLoading = false;
        detailError = "";
        deviceList.clear();
        selectedDeviceId = "";
        devicesFetchedAtMs = 0L;
        devicesLoading = false;
        volumePercent = -1;
        IMAGE_CACHE.clear();
        IMAGE_IN_FLIGHT.clear();
        IMAGE_FAILED.clear();
    }

    // ------------------------------------------------------------------ OAuth PKCE

    private static void ensureLoaded() {
        synchronized (LOCK) {
            if (loaded)
                return;
            loaded = true;
            loadConfigLocked();
            clientId = PUBLIC_CLIENT_ID;
            if (!refreshToken.isBlank()) {
                status = Status.CONNECTING;
                long generation = authGeneration;
                IO.execute(() -> {
                    if (refreshAccessToken()) {
                        synchronized (LOCK) {
                            if (generation != authGeneration)
                                return;
                            status = Status.CONNECTED;
                            errorMessage = "";
                        }
                        startPolling();
                    } else {
                        synchronized (LOCK) {
                            if (generation == authGeneration)
                                setFatalError("Spotify session expired, reconnect");
                        }
                    }
                });
            }
        }
    }

    private static boolean isCurrentAuth(long generation) {
        synchronized (LOCK) {
            return generation == authGeneration;
        }
    }

    private static void setAuthError(long generation, String message) {
        synchronized (LOCK) {
            if (generation != authGeneration)
                return;
            if (status == Status.CONNECTING)
                status = Status.ERROR;
            errorMessage = message == null ? "" : message;
        }
    }

    private static void beginAuth(long generation) {
        String id;
        synchronized (LOCK) {
            if (generation != authGeneration)
                return;
            id = clientId;
        }
        closeCallbackServer();
        try {
            ServerSocket server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), REDIRECT_PORT));
            server.setSoTimeout(180_000);
            synchronized (LOCK) {
                if (generation != authGeneration) {
                    try {
                        server.close();
                    } catch (Exception ignored) {
                    }
                    return;
                }
                callbackServer = server;
            }
        } catch (Exception error) {
            setAuthError(generation, "Could not open callback port " + REDIRECT_PORT
                    + " (is another login running?)");
            return;
        }

        String verifier = randomUrlToken(64);
        String challenge = base64Url(sha256(verifier.getBytes(StandardCharsets.US_ASCII)));
        String state = randomUrlToken(24);
        synchronized (LOCK) {
            pendingState = state;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("client_id", id);
        params.put("response_type", "code");
        params.put("redirect_uri", REDIRECT_URI);
        params.put("code_challenge_method", "S256");
        params.put("code_challenge", challenge);
        params.put("scope", SCOPES);
        params.put("state", state);
        String authorizeUrl = "https://accounts.spotify.com/authorize?" + formEncode(params);
        BrowserUtil.open(authorizeUrl);

        try {
            ServerSocket server;
            synchronized (LOCK) {
                server = callbackServer;
            }
            if (server == null || !isCurrentAuth(generation))
                return;
            try (Socket socket = server.accept()) {
                socket.setSoTimeout(10_000);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                String requestLine = reader.readLine();
                String path = "/";
                if (requestLine != null) {
                    String[] parts = requestLine.split(" ");
                    if (parts.length >= 2)
                        path = parts[1];
                }
                Map<String, String> query = parseQuery(path);
                boolean stateOk = state.equals(query.get("state"));
                String code = query.get("code");
                String authError = query.get("error");
                String body;
                if (authError != null && !authError.isBlank()) {
                    body = "Spotify authorization was cancelled. You can close this tab.";
                    setAuthError(generation, "Spotify authorization cancelled");
                } else if (!stateOk) {
                    body = "Invalid OAuth state. You can close this tab.";
                    setAuthError(generation, "Spotify authorization state mismatch");
                } else if (code == null || code.isBlank()) {
                    body = "Missing authorization code. You can close this tab.";
                    setAuthError(generation, "Spotify authorization failed");
                } else {
                    body = "Spotify connected. You can close this tab and return to Minecraft.";
                }
                writeHtml(socket.getOutputStream(), body);
                if (stateOk && code != null && !code.isBlank()) {
                    exchangeCode(code, verifier, generation);
                }
            }
        } catch (SocketTimeoutException timeout) {
            setAuthError(generation, "Spotify authorization timed out");
        } catch (Exception error) {
            if (isCurrentAuth(generation))
                setAuthError(generation, "Spotify authorization failed: " + message(error));
        } finally {
            synchronized (LOCK) {
                if (generation == authGeneration)
                    closeCallbackServer();
            }
        }
    }

    private static void exchangeCode(String code, String verifier, long generation) {
        String id;
        synchronized (LOCK) {
            if (generation != authGeneration)
                return;
            id = clientId;
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "authorization_code");
        form.put("code", code);
        form.put("redirect_uri", REDIRECT_URI);
        form.put("client_id", id);
        form.put("code_verifier", verifier);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                    .timeout(Duration.ofSeconds(12))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formEncode(form)))
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                setAuthError(generation, tokenErrorMessage(response));
                return;
            }
            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            synchronized (LOCK) {
                if (generation != authGeneration)
                    return;
                accessToken = string(json, "access_token");
                String newRefresh = string(json, "refresh_token");
                if (!newRefresh.isBlank())
                    refreshToken = newRefresh;
                long expiresIn = json.has("expires_in") ? json.get("expires_in").getAsLong() : 3600L;
                expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L;
                status = Status.CONNECTED;
                errorMessage = "";
                rateLimitedUntilMs = 0L;
                rateLimitBackoffSeconds = 0L;
                persistLocked();
            }
            MusicPlayer.useSpotifySource();
            startPolling();
        } catch (Exception error) {
            setAuthError(generation, "Spotify token exchange failed: " + message(error));
        }
    }

    private static boolean refreshAccessToken() {
        String id;
        String refresh;
        long generation;
        synchronized (LOCK) {
            generation = authGeneration;
            id = clientId;
            refresh = refreshToken;
        }
        if (id.isBlank() || refresh.isBlank())
            return false;
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", refresh);
        form.put("client_id", id);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                    .timeout(Duration.ofSeconds(12))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formEncode(form)))
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            lastRefreshStatus = response.statusCode();
            if (response.statusCode() != 200)
                return false;
            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            synchronized (LOCK) {
                if (generation != authGeneration)
                    return false;
                accessToken = string(json, "access_token");
                String rotated = string(json, "refresh_token");
                if (!rotated.isBlank())
                    refreshToken = rotated;
                long expiresIn = json.has("expires_in") ? json.get("expires_in").getAsLong() : 3600L;
                expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L;
                persistLocked();
            }
            return true;
        } catch (Exception ignored) {
            lastRefreshStatus = -1;
            return false;
        }
    }

    private static boolean sessionRejected() {
        return lastRefreshStatus == 400 || lastRefreshStatus == 401;
    }

    // ------------------------------------------------------------------ local MPRIS fallback

    /** Reads the desktop Spotify/Sonora player over MPRIS so the HUD still works when Web API is rate limited. */
    private static void refreshMprisNowPlaying() {
        NowPlaying next = null;
        try {
            String service = mprisService;
            if (service == null || service.isBlank()) {
                service = findMprisService();
                if (!service.isBlank())
                    mprisService = service;
            }
            if (!service.isBlank()) {
                JsonObject props = readMprisProperties(service);
                if (props == null) {
                    mprisService = "";
                } else {
                    next = parseMprisNowPlaying(props, service);
                }
            }
        } catch (Exception ignored) {
        }
        if (next == null)
            next = SonoraCli.current();
        NowPlaying previous = mprisNowPlaying;
        mprisNowPlaying = next;
        if (next == null) {
            mprisLastKey = "";
            mprisLastPlaying = false;
            if (previous != null)
                refreshArtwork();
            return;
        }
        synchronized (LOCK) {
            if (status == Status.CONNECTED)
                errorMessage = "";
            if (next.volumePercent() >= 0)
                volumePercent = next.volumePercent();
        }
        boolean started = next.playing() && (!next.id().equals(mprisLastKey) || !mprisLastPlaying);
        mprisLastKey = next.id();
        mprisLastPlaying = next.playing();
        refreshArtwork();
        if (started)
            MusicPlayer.onExternalPlaybackStarted();
    }

    private static String findMprisService() {
        String out = runMprisCommand("list", "--no-legend");
        if (out == null || out.isBlank())
            return "";
        try {
            JsonElement parsed = JsonParser.parseString(out);
            if (!parsed.isJsonArray())
                return "";
            String fallback = "";
            for (JsonElement element : parsed.getAsJsonArray()) {
                if (!element.isJsonObject())
                    continue;
                JsonObject entry = element.getAsJsonObject();
                JsonElement nameEl = entry.get("name");
                if (nameEl == null || !nameEl.isJsonPrimitive())
                    continue;
                String name = nameEl.getAsString();
                if (!name.startsWith("org.mpris.MediaPlayer2."))
                    continue;
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.contains("spotify") || lower.contains("sonora"))
                    return name;
                if (fallback.isBlank())
                    fallback = name;
            }
            return fallback;
        } catch (Exception ignored) {
            return "";
        }
    }

    private static JsonObject readMprisProperties(String service) {
        String out = runMprisCommand("call", service, "/org/mpris/MediaPlayer2",
                "org.freedesktop.DBus.Properties", "GetAll", "s", "org.mpris.MediaPlayer2.Player");
        if (out == null || out.isBlank())
            return null;
        try {
            JsonObject root = JsonParser.parseString(out).getAsJsonObject();
            JsonArray data = root.getAsJsonArray("data");
            if (data == null || data.isEmpty() || !data.get(0).isJsonObject())
                return null;
            return data.get(0).getAsJsonObject();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String runMprisCommand(String... args) {
        String[] command = new String[args.length + 3];
        command[0] = "busctl";
        command[1] = "--user";
        command[2] = "--json=short";
        System.arraycopy(args, 0, command, 3, args.length);
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            if (!process.waitFor(1200L, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return null;
            }
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        } finally {
            if (process != null && process.isAlive())
                process.destroyForcibly();
        }
    }

    private static NowPlaying parseMprisNowPlaying(JsonObject props, String service) {
        String playback = mprisString(props, "PlaybackStatus");
        if (!"Playing".equals(playback) && !"Paused".equals(playback))
            return null;
        JsonObject metadata = null;
        JsonElement metaWrap = props.get("Metadata");
        if (metaWrap != null && metaWrap.isJsonObject()) {
            JsonElement md = metaWrap.getAsJsonObject().get("data");
            if (md != null && md.isJsonObject())
                metadata = md.getAsJsonObject();
        }
        if (metadata == null)
            return null;
        String title = mprisString(metadata, "xesam:title");
        if (title.isBlank())
            return null;
        String url = mprisString(metadata, "xesam:url");
        String serviceLower = service == null ? "" : service.toLowerCase(Locale.ROOT);
        if (!url.contains("open.spotify.com") && !serviceLower.contains("spotify")
                && !serviceLower.contains("sonora"))
            return null;
        String artists = mprisArtists(metadata);
        String album = mprisString(metadata, "xesam:album");
        String artUrl = mprisString(metadata, "mpris:artUrl");
        long lengthMicros = mprisLong(metadata, "mpris:length", 0L);
        long durationMs = lengthMicros > 0L ? lengthMicros / 1000L : 0L;
        long progressMs = Math.max(0L, mprisLong(props, "Position", 0L) / 1000L);
        if (durationMs > 0L)
            progressMs = Math.min(progressMs, durationMs);
        double volume = mprisDouble(props, "Volume", -1.0);
        int volumePercent = volume >= 0.0
                ? Math.clamp((int) Math.round(volume * 100.0), 0, 100) : -1;
        boolean shuffle = mprisBool(props, "Shuffle");
        String repeat = switch (mprisString(props, "LoopStatus")) {
            case "Track" -> "track";
            case "Playlist" -> "context";
            default -> "off";
        };
        String id = url;
        int trackIdx = url.indexOf("/track/");
        if (trackIdx >= 0) {
            id = url.substring(trackIdx + 7);
            int query = id.indexOf('?');
            if (query >= 0)
                id = id.substring(0, query);
        }
        if (id.isBlank())
            id = mprisString(metadata, "mpris:trackid");
        return new NowPlaying(id, title, artists, album, artUrl, durationMs, progressMs,
                "Playing".equals(playback), System.nanoTime(), "", shuffle, repeat, volumePercent);
    }

    private static String mprisArtists(JsonObject metadata) {
        JsonElement data = mprisData(metadata, "xesam:artist");
        if (data == null)
            return "";
        if (data.isJsonArray()) {
            StringBuilder joined = new StringBuilder();
            for (JsonElement element : data.getAsJsonArray()) {
                if (!element.isJsonPrimitive())
                    continue;
                if (!joined.isEmpty())
                    joined.append(", ");
                joined.append(element.getAsString());
            }
            return joined.toString();
        }
        return data.isJsonPrimitive() ? data.getAsString() : "";
    }

    private static JsonElement mprisData(JsonObject map, String key) {
        if (map == null)
            return null;
        JsonElement wrap = map.get(key);
        if (wrap == null || !wrap.isJsonObject())
            return null;
        return wrap.getAsJsonObject().get("data");
    }

    private static String mprisString(JsonObject map, String key) {
        JsonElement data = mprisData(map, key);
        return data != null && data.isJsonPrimitive() ? data.getAsString() : "";
    }

    private static long mprisLong(JsonObject map, String key, long fallback) {
        JsonElement data = mprisData(map, key);
        try {
            return data != null && data.isJsonPrimitive() ? data.getAsLong() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static double mprisDouble(JsonObject map, String key, double fallback) {
        JsonElement data = mprisData(map, key);
        try {
            return data != null && data.isJsonPrimitive() ? data.getAsDouble() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static boolean mprisBool(JsonObject map, String key) {
        JsonElement data = mprisData(map, key);
        try {
            return data != null && data.isJsonPrimitive() && data.getAsBoolean();
        } catch (Exception ignored) {
            return false;
        }
    }

    // ------------------------------------------------------------------ polling

    private static void startPolling() {
        synchronized (LOCK) {
            if (pollFuture != null && !pollFuture.isDone())
                return;
            pollFuture = SCHEDULER.scheduleWithFixedDelay(SpotifyService::pollOnce, 0L, 5L, TimeUnit.SECONDS);
        }
    }

    private static void cancelPollLocked() {
        if (pollFuture != null) {
            pollFuture.cancel(false);
            pollFuture = null;
        }
    }

    private static void queuePoll(long delayMs) {
        if (!connected())
            return;
        if (pollQueued)
            return;
        pollQueued = true;
        SCHEDULER.schedule(() -> {
            pollQueued = false;
            pollOnce();
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    public static void pollNow() {
        queuePoll(0L);
    }

    private static void pollOnce() {
        pollOnce(true);
    }

    private static void pollOnce(boolean allowRefreshRetry) {
        if (!connected())
            return;
        refreshMprisNowPlaying();
        if (mprisNowPlaying != null)
            return;
        long nowMs = System.currentTimeMillis();
        if (nowMs < rateLimitedUntilMs)
            return;
        if (needsRefresh()) {
            if (!refreshAccessToken()) {
                if (sessionRejected())
                    setFatalError("Spotify session expired, reconnect");
                else
                    setError("Spotify unavailable, retrying");
                return;
            }
        }
        String token;
        synchronized (LOCK) {
            token = accessToken;
        }
        if (token.isBlank())
            return;
        try {
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create("https://api.spotify.com/v1/me/player/currently-playing"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            if (code == 401) {
                if (allowRefreshRetry && refreshAccessToken()) {
                    pollOnce(false);
                } else if (sessionRejected() || !allowRefreshRetry) {
                    setFatalError("Spotify session expired, reconnect");
                } else {
                    setError("Spotify unavailable, retrying");
                }
                return;
            }
            if (code == 204 || code == 202) {
                rateLimitBackoffSeconds = 0L;
                rateLimitedUntilMs = 0L;
                setNowPlaying(null);
                synchronized (LOCK) {
                    errorMessage = "";
                }
                return;
            }
            if (code == 429) {
                noteRateLimit(retryAfterSeconds(response.headers(), 8L));
                return;
            }
            if (code < 200 || code >= 300) {
                setError(apiFailure("Spotify request failed", code));
                return;
            }
            rateLimitBackoffSeconds = 0L;
            rateLimitedUntilMs = 0L;
            String body = response.body();
            if (body == null || body.isBlank()) {
                setNowPlaying(null);
                return;
            }
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            boolean playing = json.has("is_playing") && json.get("is_playing").getAsBoolean();
            long progress = json.has("progress_ms") && !json.get("progress_ms").isJsonNull()
                    ? json.get("progress_ms").getAsLong() : 0L;
            JsonElement itemEl = json.get("item");
            if (itemEl == null || itemEl.isJsonNull() || !itemEl.isJsonObject()) {
                setNowPlaying(null);
                return;
            }
            String type = string(json, "currently_playing_type");
            if (!type.isBlank() && !type.equals("track")) {
                setNowPlaying(null);
                return;
            }
            Track track = parseTrack(itemEl.getAsJsonObject());
            if (track == null) {
                setNowPlaying(null);
                return;
            }
            String contextUri = "";
            if (json.has("context") && json.get("context").isJsonObject())
                contextUri = string(json.getAsJsonObject("context"), "uri");
            boolean shuffle = json.has("shuffle_state") && json.get("shuffle_state").getAsBoolean();
            String repeat = string(json, "repeat_state");
            if (repeat.isBlank())
                repeat = "off";
            int volume = -1;
            if (json.has("device") && json.get("device").isJsonObject()) {
                JsonObject device = json.getAsJsonObject("device");
                if (device.has("volume_percent") && !device.get("volume_percent").isJsonNull())
                    volume = device.get("volume_percent").getAsInt();
            }
            if (volume >= 0)
                volumePercent = Math.clamp(volume, 0, 100);
            NowPlaying next = new NowPlaying(
                    track.id(),
                    track.title(),
                    track.artists(),
                    track.album(),
                    track.imageUrl(),
                    track.durationMs(),
                    progress,
                    playing,
                    System.nanoTime(),
                    contextUri == null ? "" : contextUri,
                    shuffle,
                    repeat,
                    volume
            );
            setNowPlaying(next);
            synchronized (LOCK) {
                errorMessage = "";
            }
        } catch (Exception error) {
            setError("Spotify poll failed: " + message(error));
        }
    }

    private static void setNowPlaying(NowPlaying next) {
        boolean startedPlayback = false;
        boolean hadTrack;
        synchronized (LOCK) {
            NowPlaying previous = nowPlaying;
            hadTrack = previous != null;
            if (next != null && next.playing()) {
                startedPlayback = previous == null || !previous.playing()
                        || !previous.id().equals(next.id())
                        || !previous.title().equals(next.title());
            }
            nowPlaying = next;
        }
        if (next == null) {
            if (hadTrack)
                clearArtwork();
        } else {
            refreshArtwork();
            if (startedPlayback)
                MusicPlayer.onExternalPlaybackStarted();
        }
    }

    private static void clearArtwork() {
        ARTWORK_GENERATION.incrementAndGet();
        artworkUrl = "";
        artworkBytes = null;
        failedArtworkUrl = "";
    }

    private static void downloadArtwork(String url, long generation) {
        if (url == null || url.isBlank())
            return;
        try {
            byte[] body;
            if (url.startsWith("file:")) {
                Path file = Path.of(URI.create(url));
                if (!Files.isRegularFile(file) || Files.size(file) > 8L * 1024L * 1024L) {
                    if (ARTWORK_GENERATION.get() == generation)
                        failedArtworkUrl = url;
                    return;
                }
                body = Files.readAllBytes(file);
            } else {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(12))
                        .header("User-Agent", "LlwvmClient/1.0")
                        .GET()
                        .build();
                HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) {
                    if (ARTWORK_GENERATION.get() == generation)
                        failedArtworkUrl = url;
                    return;
                }
                body = response.body();
            }
            if (body == null || body.length == 0 || body.length > 8 * 1024 * 1024) {
                if (ARTWORK_GENERATION.get() == generation)
                    failedArtworkUrl = url;
                return;
            }
            if (ARTWORK_GENERATION.get() != generation)
                return;
            artworkBytes = body;
        } catch (Exception ignored) {
            if (ARTWORK_GENERATION.get() == generation)
                failedArtworkUrl = url;
        }
    }

    private static boolean needsRefresh() {
        synchronized (LOCK) {
            return !accessToken.isBlank() && System.currentTimeMillis() >= expiresAtMs - 60_000L;
        }
    }

    // ------------------------------------------------------------------ HTTP helpers

    private record ApiResponse(int code, String body, long retryAfterSeconds) {
    }

    private static ApiResponse apiRequest(String method, String url, String body, String contentType) {
        return apiRequest(method, url, body, contentType, 0);
    }

    private static ApiResponse apiGet(String url) {
        return apiRequest("GET", url, null, null, 0);
    }

    private static ApiResponse apiSend(String method, String url, String body) {
        return apiRequest(method, url, body,
                body == null || body.isEmpty() ? null : "application/json", 0);
    }

    private static int sendAuthorized(String method, String url, String body) {
        return apiRequest(method, url, body, null, 0).code();
    }

    private static ApiResponse apiRequest(String method, String url, String body,
                                          String contentType, int attempt) {
        long cooldown = rateLimitedUntilMs - System.currentTimeMillis();
        if (cooldown > 0L)
            return new ApiResponse(429, "", Math.max(1L, (cooldown + 999L) / 1000L));
        if (needsRefresh()) {
            if (!refreshAccessToken()) {
                if (sessionRejected())
                    setFatalError("Spotify session expired, reconnect");
                return new ApiResponse(401, "", 0);
            }
        }
        String token;
        synchronized (LOCK) {
            token = accessToken;
        }
        if (token.isBlank())
            return new ApiResponse(401, "", 0);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/json");
            if (contentType != null && !contentType.isBlank())
                builder.header("Content-Type", contentType);
            if ("PUT".equals(method)) {
                builder.PUT(body == null || body.isEmpty()
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
            } else if ("POST".equals(method)) {
                builder.POST(body == null || body.isEmpty()
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
            } else if ("DELETE".equals(method)) {
                builder.DELETE();
            } else {
                builder.GET();
            }
            HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            if (code == 401 && attempt == 0) {
                if (refreshAccessToken())
                    return apiRequest(method, url, body, contentType, 1);
                if (sessionRejected())
                    setFatalError("Spotify session expired, reconnect");
            }
            long retryAfter = 0L;
            if (code == 429) {
                retryAfter = retryAfterSeconds(response.headers(), 5L);
                noteRateLimit(retryAfter);
            }
            return new ApiResponse(code, response.body() == null ? "" : response.body(), retryAfter);
        } catch (Exception error) {
            setError("Spotify request failed: " + message(error));
            return new ApiResponse(-1, "", 0);
        }
    }

    private static long retryAfterSeconds(HttpHeaders headers, long fallback) {
        long seconds = headers.firstValueAsLong("Retry-After").orElse(-1L);
        if (seconds >= 0L)
            return seconds;
        String raw = headers.firstValue("Retry-After").orElse("");
        if (!raw.isBlank()) {
            try {
                Instant when = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                return Math.max(0L, Duration.between(Instant.now(), when).getSeconds());
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }
    /** Honors Spotify's Retry-After; backs off further only when the header is missing. */
    private static synchronized void noteRateLimit(long retryAfter) {
        long wait;
        if (retryAfter > 0L) {
            wait = retryAfter + 1L;
        } else {
            long previous = rateLimitBackoffSeconds;
            wait = previous > 0L ? Math.min(previous * 2L, 60L) : 5L;
        }
        wait = Math.clamp(wait, 1L, 10L * 60L);
        rateLimitBackoffSeconds = wait;
        rateLimitedUntilMs = Math.max(rateLimitedUntilMs,
                System.currentTimeMillis() + wait * 1000L);
    }
    private static String apiFailure(String prefix, int code) {
        if (code == 429)
            return "Spotify rate limited, wait a moment";
        return prefix + " (" + code + ")";
    }
    private static void setError(String message) {
        synchronized (LOCK) {
            // Connected sessions keep polling through transient network errors;
            // only setup/auth failures move the state machine to ERROR.
            if (status == Status.CONNECTING)
                status = Status.ERROR;
            errorMessage = message == null ? "" : message;
        }
    }

    private static void setFatalError(String message) {
        synchronized (LOCK) {
            status = Status.ERROR;
            cancelPollLocked();
            errorMessage = message == null ? "" : message;
        }
    }

    private static String tokenErrorMessage(HttpResponse<String> response) {
        try {
            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            String error = string(json, "error");
            String description = string(json, "error_description");
            if (!description.isBlank())
                return "Spotify login failed: " + description;
            if (!error.isBlank())
                return "Spotify login failed: " + error;
        } catch (Exception ignored) {
        }
        return "Spotify login failed (" + response.statusCode() + ")";
    }

    private static void closeCallbackServer() {
        ServerSocket server;
        synchronized (LOCK) {
            server = callbackServer;
            callbackServer = null;
        }
        if (server != null) {
            try {
                server.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void writeHtml(OutputStream out, String message) {
        try {
            String html = "<!doctype html><html><head><meta charset=\"utf-8\"><title>Llwvm Spotify</title>"
                    + "<style>body{font-family:system-ui,sans-serif;background:#111;color:#eee;display:flex;"
                    + "align-items:center;justify-content:center;height:100vh;margin:0}div{max-width:420px;"
                    + "padding:28px;border-radius:20px;background:#1d1b20;text-align:center;font-size:16px}</style>"
                    + "</head><body><div>" + message + "</div></body></html>";
            byte[] body = html.getBytes(StandardCharsets.UTF_8);
            String header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                    + body.length + "\r\nConnection: close\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
        } catch (Exception ignored) {
        }
    }

    private static String randomUrlToken(int length) {
        byte[] bytes = new byte[Math.max(16, length)];
        RANDOM.nextBytes(bytes);
        String encoded = base64Url(bytes).replace("=", "");
        // PKCE verifier must be 43-128 characters of unreserved URL characters.
        StringBuilder out = new StringBuilder(length);
        for (int i = 0; out.length() < length; i++)
            out.append(encoded.charAt(i % encoded.length()));
        return out.toString();
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (Exception error) {
            return input;
        }
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String formEncode(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!sb.isEmpty())
                sb.append('&');
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            sb.append('=');
            sb.append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static Map<String, String> parseQuery(String path) {
        Map<String, String> out = new LinkedHashMap<>();
        int q = path.indexOf('?');
        if (q < 0 || q + 1 >= path.length())
            return out;
        String query = path.substring(q + 1);
        for (String pair : query.split("&")) {
            if (pair.isEmpty())
                continue;
            int eq = pair.indexOf('=');
            String key = eq >= 0 ? pair.substring(0, eq) : pair;
            String value = eq >= 0 ? pair.substring(eq + 1) : "";
            out.put(java.net.URLDecoder.decode(key, StandardCharsets.UTF_8),
                    java.net.URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return out;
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

    private static String message(Throwable error) {
        if (error == null)
            return "unknown error";
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }

    // ------------------------------------------------------------------ persistence

    private static void loadConfigLocked() {
        try {
            if (!Files.isRegularFile(CONFIG_FILE))
                return;
            JsonObject json = JsonParser.parseString(Files.readString(CONFIG_FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            if (json.has("accessToken"))
                accessToken = json.get("accessToken").getAsString();
            if (json.has("refreshToken"))
                refreshToken = json.get("refreshToken").getAsString();
            if (json.has("expiresAtMs"))
                expiresAtMs = json.get("expiresAtMs").getAsLong();
        } catch (Throwable ignored) {
        }
    }

    private static void persistLocked() {
        try {
            JsonObject json = new JsonObject();
            json.addProperty("accessToken", accessToken);
            json.addProperty("refreshToken", refreshToken);
            json.addProperty("expiresAtMs", expiresAtMs);
            Path parent = CONFIG_FILE.getParent();
            if (parent != null)
                Files.createDirectories(parent);
            Files.writeString(CONFIG_FILE, json.toString(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }
}
