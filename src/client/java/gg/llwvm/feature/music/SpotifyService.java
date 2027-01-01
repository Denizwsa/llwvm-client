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
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Spotify Web API integration using Authorization Code with PKCE.
 * Uses only JDK {@link HttpClient} and Gson (no extra dependencies).
 * Requires a user-supplied Spotify application Client ID; tokens are stored
 * locally in {@code llwvm/spotify.json} and never logged.
 */
public final class SpotifyService {
    public enum Status { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

    public record NowPlaying(String id, String title, String artists, String album,
                             String imageUrl, long durationMs, long progressMs,
                             boolean playing, long fetchedAtNanos) {
        public boolean hasArt() {
            return imageUrl != null && !imageUrl.isBlank();
        }
    }

    public static final int REDIRECT_PORT = 24816;
    public static final String REDIRECT_URI = "http://127.0.0.1:" + REDIRECT_PORT + "/callback";
    private static final String SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing";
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
    private static String clientId = "";
    private static String accessToken = "";
    private static String refreshToken = "";
    private static long expiresAtMs;
    private static String errorMessage = "";
    private static NowPlaying nowPlaying;
    private static volatile String artworkUrl = "";
    private static volatile byte[] artworkBytes;
    private static final AtomicLong ARTWORK_GENERATION = new AtomicLong();

    private static ServerSocket callbackServer;
    private static volatile String pendingState = "";
    private static ScheduledFuture<?> pollFuture;
    private static volatile boolean pollQueued;
    private static long authGeneration;
    private static volatile long rateLimitedUntilMs;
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
        ensureLoaded();
        synchronized (LOCK) {
            return clientId;
        }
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

    public static void connect(String rawClientId) {
        ensureLoaded();
        String id = rawClientId == null ? "" : rawClientId.trim();
        if (id.isEmpty()) {
            synchronized (LOCK) {
                status = Status.ERROR;
                errorMessage = "Paste your Spotify app Client ID first";
            }
            return;
        }
        long generation;
        synchronized (LOCK) {
            clientId = id;
            errorMessage = "";
            status = Status.CONNECTING;
            cancelPollLocked();
            generation = ++authGeneration;
            persistLocked();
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
            errorMessage = "";
            pendingState = "";
            rateLimitedUntilMs = 0L;
            cancelPollLocked();
            persistLocked();
        }
        closeCallbackServer();
        clearArtwork();
    }

    public static void togglePlayback() {
        NowPlaying current = nowPlaying();
        if (!connected())
            return;
        boolean shouldPause = current != null && current.playing();
        String endpoint = shouldPause ? "pause" : "play";
        long pos = positionMs();
        long now = System.nanoTime();
        if (current != null) {
            synchronized (LOCK) {
                NowPlaying c = nowPlaying;
                if (c != null) {
                    nowPlaying = new NowPlaying(c.id(), c.title(), c.artists(), c.album(),
                            c.imageUrl(), c.durationMs(), pos, !shouldPause, now);
                }
            }
        }
        IO.execute(() -> {
            int code = sendAuthorized("PUT", "https://api.spotify.com/v1/me/player/" + endpoint, null);
            if (code == 204 || code == 200) {
                queuePoll(450L);
            } else {
                setError("Spotify playback control failed (" + code + ")");
                queuePoll(1500L);
            }
        });
    }

    public static void next() {
        if (!connected())
            return;
        IO.execute(() -> {
            int code = sendAuthorized("POST", "https://api.spotify.com/v1/me/player/next", "");
            if (code == 204 || code == 200) {
                queuePoll(700L);
            } else {
                setError("Spotify skip failed (" + code + ")");
            }
        });
    }

    public static void previous() {
        if (!connected())
            return;
        IO.execute(() -> {
            int code = sendAuthorized("POST", "https://api.spotify.com/v1/me/player/previous", "");
            if (code == 204 || code == 200) {
                queuePoll(700L);
            } else {
                setError("Spotify previous failed (" + code + ")");
            }
        });
    }

    public static void seekMs(long ms) {
        if (!connected())
            return;
        long target = Math.max(0L, ms);
        synchronized (LOCK) {
            NowPlaying c = nowPlaying;
            if (c != null) {
                long clamped = c.durationMs() > 0 ? Math.min(target, c.durationMs()) : target;
                nowPlaying = new NowPlaying(c.id(), c.title(), c.artists(), c.album(),
                        c.imageUrl(), c.durationMs(), clamped, c.playing(), System.nanoTime());
            }
        }
        IO.execute(() -> {
            int code = sendAuthorized("PUT",
                    "https://api.spotify.com/v1/me/player/seek?position_ms=" + target, null);
            if (code == 204 || code == 200) {
                queuePoll(900L);
            } else {
                setError("Spotify seek failed (" + code + ")");
                queuePoll(1500L);
            }
        });
    }

    // ------------------------------------------------------------------ OAuth PKCE

    private static void ensureLoaded() {
        synchronized (LOCK) {
            if (loaded)
                return;
            loaded = true;
            loadConfigLocked();
            if (!clientId.isBlank() && !refreshToken.isBlank()) {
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
                        pollNow();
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
        params.put("show_dialog", "true");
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
                persistLocked();
            }
            MusicPlayer.useSpotifySource();
            startPolling();
            pollNow();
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

    // ------------------------------------------------------------------ polling

    private static void startPolling() {
        synchronized (LOCK) {
            if (pollFuture != null && !pollFuture.isDone())
                return;
            pollFuture = SCHEDULER.scheduleWithFixedDelay(SpotifyService::pollOnce, 0L, 3L, TimeUnit.SECONDS);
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
                setNowPlaying(null);
                synchronized (LOCK) {
                    errorMessage = "";
                }
                return;
            }
            if (code == 429) {
                long retryAfter = response.headers().firstValueAsLong("Retry-After").orElse(8L);
                long delayMs = Math.clamp(retryAfter, 3L, 30L) * 1000L;
                rateLimitedUntilMs = System.currentTimeMillis() + delayMs;
                setError("Spotify rate limited, retrying");
                return;
            }
            if (code < 200 || code >= 300) {
                setError("Spotify request failed (" + code + ")");
                return;
            }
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
            JsonObject item = itemEl.getAsJsonObject();
            String type = string(json, "currently_playing_type");
            if (!type.isBlank() && !type.equals("track")) {
                setNowPlaying(null);
                return;
            }
            String id = string(item, "id");
            String title = string(item, "name");
            if (title.isBlank()) {
                setNowPlaying(null);
                return;
            }
            String artists = "";
            if (item.has("artists") && item.get("artists").isJsonArray()) {
                JsonArray arr = item.getAsJsonArray("artists");
                StringBuilder sb = new StringBuilder();
                for (JsonElement el : arr) {
                    if (!el.isJsonObject())
                        continue;
                    String name = string(el.getAsJsonObject(), "name");
                    if (name.isBlank())
                        continue;
                    if (!sb.isEmpty())
                        sb.append(", ");
                    sb.append(name);
                }
                artists = sb.toString();
            }
            String album = "";
            String image = "";
            if (item.has("album") && item.get("album").isJsonObject()) {
                JsonObject albumObj = item.getAsJsonObject("album");
                album = string(albumObj, "name");
                if (albumObj.has("images") && albumObj.get("images").isJsonArray()) {
                    JsonArray images = albumObj.getAsJsonArray("images");
                    String best = "";
                    int bestScore = Integer.MAX_VALUE;
                    for (JsonElement el : images) {
                        if (!el.isJsonObject())
                            continue;
                        JsonObject img = el.getAsJsonObject();
                        String url = string(img, "url");
                        if (url.isBlank())
                            continue;
                        int w = img.has("width") && !img.get("width").isJsonNull()
                                ? img.get("width").getAsInt() : 0;
                        int score = Math.abs((w > 0 ? w : 640) - 320);
                        if (image.isBlank() || score < bestScore) {
                            best = url;
                            bestScore = score;
                        }
                    }
                    image = best;
                }
            }
            long duration = item.has("duration_ms") && !item.get("duration_ms").isJsonNull()
                    ? item.get("duration_ms").getAsLong() : 0L;
            NowPlaying next = new NowPlaying(
                    id == null ? "" : id,
                    title,
                    artists,
                    album,
                    image == null ? "" : image,
                    duration,
                    progress,
                    playing,
                    System.nanoTime()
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
            byte[] body = response.body();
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

    private static int sendAuthorized(String method, String url, String body) {
        return sendAuthorized(method, url, body, 0);
    }

    private static int sendAuthorized(String method, String url, String body, int attempt) {
        if (needsRefresh()) {
            if (!refreshAccessToken()) {
                if (sessionRejected())
                    setFatalError("Spotify session expired, reconnect");
                return 401;
            }
        }
        String token;
        synchronized (LOCK) {
            token = accessToken;
        }
        if (token.isBlank())
            return 401;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + token);
            if ("PUT".equals(method)) {
                builder.PUT(HttpRequest.BodyPublishers.noBody());
            } else if ("POST".equals(method)) {
                builder.POST(HttpRequest.BodyPublishers.noBody());
            } else {
                builder.GET();
            }
            HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 && attempt == 0) {
                if (refreshAccessToken())
                    return sendAuthorized(method, url, body, 1);
                if (sessionRejected())
                    setFatalError("Spotify session expired, reconnect");
            }
            return response.statusCode();
        } catch (Exception error) {
            setError("Spotify request failed: " + message(error));
            return -1;
        }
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
            if (json.has("clientId"))
                clientId = json.get("clientId").getAsString();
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
            json.addProperty("clientId", clientId);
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
