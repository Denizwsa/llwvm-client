package gg.llwvm.feature.music;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.player.AudioDevice;
import javazoom.jl.player.JavaSoundAudioDevice;
import javazoom.jl.player.advanced.AdvancedPlayer;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;

/**
 * Background local music player. Supports MP3 (JLayer) and WAV (JavaSound),
 * keeps a library in {@code llwvm/music} and persists basic preferences in
 * {@code llwvm/music.json}.
 */
public final class MusicPlayer {
    public enum Repeat { OFF, ALL, ONE }

    public record Track(String fileName, Path path, String displayName, long durationMs, int totalFrames, boolean wav) {
        public String format() {
            return wav ? "WAV" : "MP3";
        }
    }

    private static final Object LOCK = new Object();
    private static final Path LIBRARY_DIR = Path.of("llwvm", "music");
    private static final Path CONFIG_FILE = Path.of("llwvm", "music.json");

    private static boolean loaded;
    private static final List<Track> tracks = new ArrayList<>();
    private static final Random random = new Random();

    private static volatile Track current;
    private static volatile int currentIndex = -1;
    private static volatile boolean playing;
    private static volatile long positionBaseMs;
    private static volatile long playStartNanos;
    private static volatile float volume = 0.7f;
    private static volatile boolean shuffle;
    private static volatile Repeat repeatMode = Repeat.OFF;
    private static volatile String errorMessage = "";
    private static String lastTrackName = "";
    private static volatile boolean spotifyPreferred = true;

    private static volatile long generation;
    private static volatile AdvancedPlayer activePlayer;
    private static volatile Thread activeThread;
    private static volatile Clip activeClip;

    static {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    shutdown();
                } catch (Throwable ignored) {
                }
            }, "llwvm-music-shutdown"));
        } catch (Throwable ignored) {
        }
    }

    private MusicPlayer() {
    }

    // ------------------------------------------------------------------ public API

    public static List<Track> tracks() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return new ArrayList<>(tracks);
        }
    }

    public static Track current() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return current;
        }
    }

    public static int currentIndex() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return currentIndex;
        }
    }

    public static boolean isPlaying() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return playing;
        }
    }

    public static boolean hasTrack() {
        return current() != null;
    }

    public static long positionMs() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return currentPositionLocked();
        }
    }

    public static long durationMs() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return current == null ? 0L : current.durationMs;
        }
    }

    public static float volume() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return volume;
        }
    }

    public static void setVolume(float value) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (Float.isNaN(value))
                return;
            volume = Math.clamp(value, 0f, 1f);
            Clip clip = activeClip;
            if (clip != null)
                applyClipVolume(clip, volume);
        }
    }

    public static boolean shuffle() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return shuffle;
        }
    }

    public static void toggleShuffle() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            shuffle = !shuffle;
            savePrefsLocked();
        }
    }

    public static Repeat repeatMode() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return repeatMode;
        }
    }

    public static void cycleRepeat() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            repeatMode = switch (repeatMode) {
                case OFF -> Repeat.ALL;
                case ALL -> Repeat.ONE;
                case ONE -> Repeat.OFF;
            };
            savePrefsLocked();
        }
    }

    public static String errorMessage() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            return errorMessage == null ? "" : errorMessage;
        }
    }

    public static void clearError() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            errorMessage = "";
        }
    }

    public static void playIndex(int index) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (index < 0 || index >= tracks.size())
                return;
            spotifyPreferred = false;
            startTrackLocked(tracks.get(index), 0L);
        }
    }

    /** Called by {@link SpotifyService} when external playback starts or resumes. */
    public static void onExternalPlaybackStarted() {
        spotifyPreferred = true;
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (playing && current != null) {
                long position = currentPositionLocked();
                cancelEngineLocked();
                positionBaseMs = position;
                playing = false;
            }
        }
    }

    /** True when transport controls should be sent to Spotify rather than the local engine. */
    public static boolean controlsSpotify() {
        return spotifyPreferred && (SpotifyService.hasTrack() || SpotifyService.connected());
    }

    // ------------------------------------------------------------------ unified active source API

    private static SpotifyService.NowPlaying spotifyNow() {
        return spotifyPreferred ? SpotifyService.nowPlaying() : null;
    }

    public static boolean activeSpotify() {
        return spotifyNow() != null;
    }

    public static boolean useSpotifySource() {
        spotifyPreferred = true;
        return SpotifyService.hasTrack();
    }

    public static void useLocalSource() {
        spotifyPreferred = false;
    }

    public static String activeTitle() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            return np == null ? null : np.title();
        }
        Track track = current();
        return track == null ? null : track.displayName();
    }

    public static String activeArtist() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            if (np == null)
                return "";
            String artists = np.artists();
            return artists == null ? "" : artists;
        }
        Track track = current();
        if (track == null)
            return "";
        String name = track.displayName();
        int dash = name.indexOf(" - ");
        return dash > 0 ? name.substring(0, dash).trim() : "";
    }

    public static String activeAlbum() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            if (np == null)
                return "";
            String album = np.album();
            return album == null ? "" : album;
        }
        return "";
    }

    public static String activeImageUrl() {
        if (!controlsSpotify())
            return "";
        SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
        return np != null && np.hasArt() ? np.imageUrl() : "";
    }

    public static byte[] activeArtworkBytes() {
        if (!controlsSpotify())
            return null;
        SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
        return np != null && np.hasArt() ? SpotifyService.artworkBytes() : null;
    }

    public static long activeDurationMs() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            return np == null ? 0L : np.durationMs();
        }
        Track track = current();
        return track == null ? 0L : track.durationMs;
    }

    public static long activePositionMs() {
        if (controlsSpotify())
            return SpotifyService.nowPlaying() == null ? 0L : SpotifyService.positionMs();
        return positionMs();
    }

    public static boolean activePlaying() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            return np != null && np.playing();
        }
        return isPlaying();
    }

    public static String activeKey() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            return np == null ? "" : "spotify:" + np.id() + ":" + np.durationMs() + ":" + np.title();
        }
        Track track = current();
        if (track == null)
            return "";
        return "local:" + track.fileName + ":" + track.durationMs;
    }

    public static void ensureActiveLyrics() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            if (np == null) {
                LyricsService.clear();
                return;
            }
            LyricsService.request("spotify:" + np.id() + ":" + np.durationMs() + ":" + np.title(),
                    np.title(), np.artists(), np.album(), np.durationMs());
            return;
        }
        Track track = current();
        if (track == null) {
            LyricsService.clear();
            return;
        }
        String name = track.displayName();
        int dash = name.indexOf(" - ");
        String artist = dash > 0 ? name.substring(0, dash).trim() : "";
        String title = dash > 0 ? name.substring(dash + 3).trim() : name;
        LyricsService.request(activeKey(), title, artist, "", track.durationMs);
    }

    public static void toggleActive() {
        if (controlsSpotify()) {
            spotifyPreferred = true;
            SpotifyService.togglePlayback();
        } else {
            toggle();
        }
    }

    public static void nextActive() {
        if (controlsSpotify()) {
            spotifyPreferred = true;
            SpotifyService.next();
        } else {
            next();
        }
    }

    public static void previousActive() {
        if (controlsSpotify()) {
            spotifyPreferred = true;
            SpotifyService.previous();
        } else {
            previous();
        }
    }

    public static void seekActiveMs(long ms) {
        if (controlsSpotify()) {
            spotifyPreferred = true;
            SpotifyService.seekMs(ms);
        } else {
            seekMs(ms);
        }
    }

    public static boolean activeShuffle() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            return np != null && np.shuffle();
        }
        return shuffle();
    }

    public static String activeRepeatState() {
        if (controlsSpotify()) {
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            String state = np == null ? null : np.repeatState();
            return state == null || state.isBlank() ? "off" : state;
        }
        return switch (repeatMode()) {
            case OFF -> "off";
            case ALL -> "context";
            case ONE -> "track";
        };
    }

    public static void toggleShuffleActive() {
        if (controlsSpotify()) {
            spotifyPreferred = true;
            SpotifyService.setShuffle(!activeShuffle());
        } else {
            toggleShuffle();
        }
    }

    public static void cycleRepeatActive() {
        if (controlsSpotify()) {
            spotifyPreferred = true;
            String next = switch (activeRepeatState()) {
                case "off" -> "context";
                case "context" -> "track";
                default -> "off";
            };
            SpotifyService.setRepeat(next);
        } else {
            cycleRepeat();
        }
    }

    public static float activeVolume() {
        if (controlsSpotify()) {
            int percent = SpotifyService.volumePercent();
            if (percent >= 0)
                return percent / 100f;
            SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
            if (np != null && np.volumePercent() >= 0)
                return np.volumePercent() / 100f;
            return volume();
        }
        return volume();
    }

    public static void previewActiveVolume(float value) {
        if (Float.isNaN(value))
            return;
        float clamped = Math.clamp(value, 0f, 1f);
        if (controlsSpotify())
            SpotifyService.previewVolume(Math.round(clamped * 100f));
        else
            setVolume(clamped);
    }

    public static void commitActiveVolume(float value) {
        if (Float.isNaN(value))
            return;
        float clamped = Math.clamp(value, 0f, 1f);
        if (controlsSpotify())
            SpotifyService.setVolume(Math.round(clamped * 100f));
        else
            setVolume(clamped);
    }

    public static void toggle() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (current == null) {
                if (!tracks.isEmpty())
                    startTrackLocked(tracks.get(0), 0L);
                return;
            }
            if (playing) {
                long position = currentPositionLocked();
                cancelEngineLocked();
                positionBaseMs = position;
                playStartNanos = 0L;
                playing = false;
                return;
            }
            long start = positionBaseMs;
            long duration = current.durationMs;
            if (duration > 0 && start >= duration - 100L)
                start = 0L;
            startTrackLocked(current, start);
        }
    }

    public static void stop() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            cancelEngineLocked();
            playing = false;
            playStartNanos = 0L;
            positionBaseMs = 0L;
        }
    }

    public static void next() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            int next = nextIndexManualLocked();
            if (next >= 0 && next < tracks.size())
                startTrackLocked(tracks.get(next), 0L);
        }
    }

    public static void previous() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (tracks.isEmpty())
                return;
            if (current != null && currentPositionLocked() > 3000L) {
                startTrackLocked(current, 0L);
                return;
            }
            int currentPos = current == null ? 0 : tracks.indexOf(current);
            int prev;
            if (shuffle && tracks.size() > 1) {
                prev = currentPos;
                for (int attempts = 0; attempts < 8 && (prev == currentPos || prev < 0); attempts++)
                    prev = random.nextInt(tracks.size());
                if (prev < 0 || prev == currentPos)
                    prev = (currentPos + tracks.size() - 1) % tracks.size();
            } else {
                prev = currentPos <= 0 ? tracks.size() - 1 : currentPos - 1;
            }
            startTrackLocked(tracks.get(prev), 0L);
        }
    }

    public static void seekMs(long ms) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (current == null)
                return;
            long duration = current.durationMs;
            long target = duration > 0 ? Math.clamp(ms, 0L, duration) : Math.max(0L, ms);
            if (playing) {
                startTrackLocked(current, target);
            } else {
                positionBaseMs = target;
                playStartNanos = 0L;
            }
        }
    }

    public static void seekRatio(float ratio) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (current == null)
                return;
            long duration = current.durationMs;
            if (duration <= 0)
                return;
            seekMs(Math.round(duration * Math.clamp(ratio, 0f, 1f)));
        }
    }

    public static void rescan() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            rescanInternalLocked();
            savePrefsLocked();
        }
    }

    /** Copies a supported audio file into the library and returns its new index. */
    public static int importFile(Path source) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (source == null || !Files.isRegularFile(source) || !isSupported(source))
                return -1;
            try {
                Files.createDirectories(LIBRARY_DIR);
                String name = source.getFileName().toString();
                Path target = LIBRARY_DIR.resolve(name);
                if (Files.exists(target)) {
                    try {
                        boolean same = Files.size(target) == Files.size(source)
                                && Files.getLastModifiedTime(target).equals(Files.getLastModifiedTime(source));
                        if (same) {
                            rescanInternalLocked();
                            return indexOfFileLocked(name);
                        }
                    } catch (Exception ignored) {
                    }
                    target = uniqueTarget(name);
                }
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                rescanInternalLocked();
                int index = indexOfFileLocked(target.getFileName().toString());
                savePrefsLocked();
                return index;
            } catch (Exception error) {
                errorMessage = "Import failed: " + message(error);
                return -1;
            }
        }
    }

    public static int importFiles(List<Path> paths) {
        if (paths == null || paths.isEmpty())
            return -1;
        int last = -1;
        for (Path path : paths) {
            if (path != null && isSupported(path))
                last = importFile(path);
        }
        return last;
    }

    public static boolean isSupported(Path path) {
        if (path == null || path.getFileName() == null)
            return false;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".mp3") || name.endsWith(".wav");
    }

    public static void persist() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            savePrefsLocked();
        }
    }

    public static void shutdown() {
        synchronized (LOCK) {
            cancelEngineLocked();
            playing = false;
            playStartNanos = 0L;
            savePrefsLocked();
        }
    }

    // ------------------------------------------------------------------ library

    private static void ensureLoadedLocked() {
        if (loaded)
            return;
        loaded = true;
        loadPrefsLocked();
        try {
            Files.createDirectories(LIBRARY_DIR);
        } catch (Exception ignored) {
        }
        rescanInternalLocked();
        if (lastTrackName != null && !lastTrackName.isBlank()) {
            int index = indexOfFileLocked(lastTrackName);
            if (index >= 0) {
                current = tracks.get(index);
                currentIndex = index;
                positionBaseMs = 0L;
            }
        }
    }

    private static void rescanInternalLocked() {
        List<Track> found = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(LIBRARY_DIR)) {
            for (Path entry : stream) {
                if (entry == null || !Files.isRegularFile(entry) || !isSupported(entry))
                    continue;
                String fileName = entry.getFileName().toString();
                boolean wav = fileName.toLowerCase(Locale.ROOT).endsWith(".wav");
                long duration = 0L;
                int frames = 0;
                if (wav) {
                    duration = scanWavDuration(entry);
                } else {
                    long[] meta = scanMp3(entry);
                    frames = (int) Math.min(Integer.MAX_VALUE, meta[0]);
                    duration = meta[1];
                }
                String display = fileName;
                int dot = display.lastIndexOf('.');
                if (dot > 0)
                    display = display.substring(0, dot);
                found.add(new Track(fileName, entry, display, duration, frames, wav));
            }
        } catch (Exception ignored) {
        }
        found.sort(Comparator.comparing(t -> t.displayName.toLowerCase(Locale.ROOT)));
        tracks.clear();
        tracks.addAll(found);

        if (current != null) {
            int index = indexOfFileLocked(current.fileName);
            if (index >= 0) {
                current = tracks.get(index);
                currentIndex = index;
            } else {
                cancelEngineLocked();
                playing = false;
                startNanosReset();
                current = null;
                currentIndex = -1;
            }
        } else {
            currentIndex = -1;
        }
    }

    private static void startNanosReset() {
        playStartNanos = 0L;
        positionBaseMs = 0L;
    }

    private static int indexOfFileLocked(String fileName) {
        if (fileName == null)
            return -1;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).fileName.equalsIgnoreCase(fileName))
                return i;
        }
        return -1;
    }

    private static Path uniqueTarget(String name) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            Path candidate = LIBRARY_DIR.resolve(base + " (" + i + ")" + ext);
            if (!Files.exists(candidate))
                return candidate;
        }
        return LIBRARY_DIR.resolve(System.currentTimeMillis() + "-" + name);
    }

    // ------------------------------------------------------------------ playback

    private static void startTrackLocked(Track track, long startMs) {
        if (track == null)
            return;
        cancelEngineLocked();
        current = track;
        currentIndex = tracks.indexOf(track);
        long duration = track.durationMs;
        long start = duration > 0 ? Math.clamp(startMs, 0L, duration) : Math.max(0L, startMs);
        positionBaseMs = start;
        playStartNanos = System.nanoTime();
        playing = true;
        errorMessage = "";
        long token = generation;
        if (track.wav)
            startWavLocked(track, start, token);
        else
            startMp3Locked(track, start, token);
    }

    private static void cancelEngineLocked() {
        generation++;
        playing = false;
        playStartNanos = 0L;

        Clip clip = activeClip;
        activeClip = null;
        if (clip != null) {
            try {
                clip.stop();
            } catch (Throwable ignored) {
            }
            try {
                clip.close();
            } catch (Throwable ignored) {
            }
        }

        AdvancedPlayer player = activePlayer;
        activePlayer = null;
        if (player != null) {
            try {
                player.close();
            } catch (Throwable ignored) {
            }
        }

        Thread thread = activeThread;
        activeThread = null;
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.interrupt();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void startMp3Locked(Track track, long startMs, long token) {
        Thread worker = new Thread(() -> mp3Loop(track, startMs, token), "llwvm-music-mp3");
        worker.setDaemon(true);
        activeThread = worker;
        worker.start();
    }

    private static void mp3Loop(Track track, long startMs, long token) {
        AdvancedPlayer player = null;
        boolean completed = false;
        try (InputStream raw = Files.newInputStream(track.path);
             InputStream stream = new BufferedInputStream(raw)) {
            int startFrame = 0;
            if (track.totalFrames > 0 && track.durationMs > 0) {
                startFrame = (int) Math.round((double) startMs / (double) track.durationMs * track.totalFrames);
                startFrame = Math.max(0, Math.min(track.totalFrames - 1, startFrame));
            }
            TrackingPlayer created = new TrackingPlayer(stream, new VolumeDevice(), startFrame);
            player = created;
            synchronized (LOCK) {
                if (generation != token)
                    return;
                activePlayer = created;
            }
            created.playFromStartFrame();

            synchronized (LOCK) {
                if (generation == token) {
                    if (activePlayer == player)
                        activePlayer = null;
                    if (activeThread == Thread.currentThread())
                        activeThread = null;
                    completed = true;
                }
            }
        } catch (Throwable error) {
            synchronized (LOCK) {
                if (generation == token) {
                    if (activePlayer == player)
                        activePlayer = null;
                    if (activeThread == Thread.currentThread())
                        activeThread = null;
                    playing = false;
                    playStartNanos = 0L;
                    errorMessage = "Could not play " + track.displayName;
                }
            }
        } finally {
            if (player != null) {
                try {
                    player.close();
                } catch (Throwable ignored) {
                }
            }
        }
        if (completed)
            handleFinished(token);
    }

    private static void startWavLocked(Track track, long startMs, long token) {
        AudioInputStream stream = null;
        Clip clip = null;
        try {
            stream = AudioSystem.getAudioInputStream(track.path.toFile());
            clip = AudioSystem.getClip();
            clip.open(stream);
            try {
                stream.close();
            } catch (Throwable ignored) {
            }
            stream = null;
            applyClipVolume(clip, volume);

            final Clip thisClip = clip;
            clip.addLineListener(event -> {
                if (event.getType() != LineEvent.Type.STOP)
                    return;
                boolean finished;
                synchronized (LOCK) {
                    finished = generation == token && activeClip == thisClip
                            && thisClip.getMicrosecondPosition()
                            >= Math.max(0L, thisClip.getMicrosecondLength() - 30000L);
                }
                if (finished) {
                    Thread advance = new Thread(() -> handleFinished(token), "llwvm-music-advance");
                    advance.setDaemon(true);
                    advance.start();
                }
            });

            long startUs = Math.max(0L, startMs) * 1000L;
            long lengthUs = clip.getMicrosecondLength();
            if (lengthUs > 0L)
                startUs = Math.min(startUs, Math.max(0L, lengthUs - 1000L));
            clip.setMicrosecondPosition(startUs);
            activeClip = clip;
            clip.start();
        } catch (Throwable error) {
            if (clip != null) {
                try {
                    clip.close();
                } catch (Throwable ignored) {
                }
            }
            if (stream != null) {
                try {
                    stream.close();
                } catch (Throwable ignored) {
                }
            }
            synchronized (LOCK) {
                if (generation == token) {
                    if (activeClip == clip)
                        activeClip = null;
                    playing = false;
                    playStartNanos = 0L;
                    errorMessage = "Could not play " + track.displayName;
                }
            }
        }
    }

    private static void handleFinished(long token) {
        synchronized (LOCK) {
            if (generation != token)
                return;
            Clip clip = activeClip;
            activeClip = null;
            if (clip != null) {
                try {
                    clip.close();
                } catch (Throwable ignored) {
                }
            }
            AdvancedPlayer player = activePlayer;
            activePlayer = null;
            if (player != null) {
                try {
                    player.close();
                } catch (Throwable ignored) {
                }
            }
            activeThread = null;
            playing = false;
            playStartNanos = 0L;
            positionBaseMs = current != null ? current.durationMs : 0L;
            int next = nextIndexAutoLocked();
            if (next >= 0 && next < tracks.size())
                startTrackLocked(tracks.get(next), 0L);
        }
    }

    private static long currentPositionLocked() {
        long duration = current == null ? 0L : current.durationMs;
        long position;
        if (playing) {
            long base = positionBaseMs;
            long started = playStartNanos;
            position = base + (started <= 0L ? 0L : Math.max(0L, (System.nanoTime() - started) / 1_000_000L));
            if (duration > 0L)
                position = Math.min(position, duration);
        } else {
            position = positionBaseMs;
            if (duration > 0L)
                position = Math.min(position, duration);
        }
        return Math.max(0L, position);
    }

    private static int nextIndexAutoLocked() {
        if (tracks.isEmpty())
            return -1;
        if (current == null)
            return 0;
        int currentPos = tracks.indexOf(current);
        if (repeatMode == Repeat.ONE)
            return currentPos >= 0 ? currentPos : 0;
        if (shuffle) {
            if (tracks.size() == 1)
                return 0;
            int pick = random.nextInt(tracks.size());
            if (pick == currentPos)
                pick = (pick + 1) % tracks.size();
            return pick;
        }
        int next = currentPos + 1;
        if (next < tracks.size())
            return next;
        return repeatMode == Repeat.ALL ? 0 : -1;
    }

    private static int nextIndexManualLocked() {
        if (tracks.isEmpty())
            return -1;
        int currentPos = current == null ? -1 : tracks.indexOf(current);
        if (shuffle) {
            if (tracks.size() == 1)
                return 0;
            int pick = currentPos;
            for (int attempts = 0; attempts < 8 && pick == currentPos; attempts++)
                pick = random.nextInt(tracks.size());
            if (pick == currentPos)
                pick = (currentPos + 1) % tracks.size();
            return pick;
        }
        int next = currentPos + 1;
        return next >= tracks.size() ? 0 : Math.max(0, next);
    }

    private static void applyClipVolume(Clip clip, float value) {
        try {
            if (!clip.isControlSupported(FloatControl.Type.MASTER_GAIN))
                return;
            FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
            float v = Math.clamp(value, 0f, 1f);
            float db = v <= 0.0001f ? gain.getMinimum()
                    : (float) (20.0 * Math.log10(Math.max(0.0001f, v)));
            gain.setValue(Math.clamp(db, gain.getMinimum(), gain.getMaximum()));
        } catch (Throwable ignored) {
        }
    }

    private static final class TrackingPlayer extends AdvancedPlayer {
        private final int startFrame;

        private TrackingPlayer(InputStream stream, AudioDevice device, int startFrame) throws JavaLayerException {
            super(stream, device);
            this.startFrame = Math.max(0, startFrame);
        }

        private void playFromStartFrame() throws JavaLayerException {
            play(startFrame, Integer.MAX_VALUE);
        }
    }

    private static final class VolumeDevice extends JavaSoundAudioDevice {
        private short[] scaled = new short[0];

        @Override
        protected void writeImpl(short[] samples, int offs, int len) throws JavaLayerException {
            float currentVolume = volume;
            if (currentVolume >= 0.999f) {
                super.writeImpl(samples, offs, len);
                return;
            }
            if (scaled.length < len)
                scaled = new short[len];
            float clamped = Math.clamp(currentVolume, 0f, 1f);
            for (int i = 0; i < len; i++)
                scaled[i] = (short) Math.round(samples[offs + i] * clamped);
            super.writeImpl(scaled, 0, len);
        }
    }

    // ------------------------------------------------------------------ preferences

    private static void loadPrefsLocked() {
        try {
            if (!Files.isRegularFile(CONFIG_FILE))
                return;
            String raw = Files.readString(CONFIG_FILE, StandardCharsets.UTF_8);
            JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
            if (json.has("volume"))
                volume = Math.clamp(json.get("volume").getAsFloat(), 0f, 1f);
            if (json.has("shuffle"))
                shuffle = json.get("shuffle").getAsBoolean();
            if (json.has("repeat")) {
                try {
                    repeatMode = Repeat.valueOf(json.get("repeat").getAsString().toUpperCase(Locale.ROOT));
                } catch (Exception ignored) {
                }
            }
            if (json.has("lastTrack"))
                lastTrackName = json.get("lastTrack").getAsString();
        } catch (Throwable ignored) {
        }
    }

    private static void savePrefsLocked() {
        try {
            JsonObject json = new JsonObject();
            json.addProperty("volume", volume);
            json.addProperty("shuffle", shuffle);
            json.addProperty("repeat", repeatMode.name());
            json.addProperty("lastTrack", current != null ? current.fileName : "");
            Path parent = CONFIG_FILE.getParent();
            if (parent != null)
                Files.createDirectories(parent);
            Files.writeString(CONFIG_FILE, json.toString(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ metadata scanners

    /** Returns {frameCount, durationMs} for an MP3 file. */
    private static long[] scanMp3(Path path) {
        long frames = 0L;
        double durationSeconds = 0.0;
        try (PushbackInputStream in = new PushbackInputStream(
                new BufferedInputStream(Files.newInputStream(path)), 10)) {
            byte[] header = new byte[10];
            int read = readFully(in, header, 0, 10);
            if (read == 10 && header[0] == 'I' && header[1] == 'D' && header[2] == '3') {
                int flags = header[5] & 0xFF;
                long size = ((long) (header[6] & 0x7F) << 21)
                        | ((long) (header[7] & 0x7F) << 14)
                        | ((long) (header[8] & 0x7F) << 7)
                        | (long) (header[9] & 0x7F);
                skipFully(in, size + ((flags & 0x10) != 0 ? 10L : 0L));
            } else if (read > 0) {
                in.unread(header, 0, read);
            }

            int b0;
            while ((b0 = in.read()) >= 0) {
                if (b0 != 0xFF)
                    continue;
                int b1 = in.read();
                if (b1 < 0)
                    break;
                if ((b1 & 0xE0) != 0xE0) {
                    if (b1 == 0xFF)
                        in.unread(b1);
                    continue;
                }
                int b2 = in.read();
                int b3 = in.read();
                if (b2 < 0 || b3 < 0)
                    break;
                int versionBits = (b1 >> 3) & 0x03;
                int layerBits = (b1 >> 1) & 0x03;
                int bitrateIndex = (b2 >> 4) & 0x0F;
                int sampleRateIndex = (b2 >> 2) & 0x03;
                if (versionBits == 1 || layerBits == 0 || bitrateIndex == 0
                        || bitrateIndex == 15 || sampleRateIndex == 3)
                    continue;

                int mpegVersion = versionBits == 3 ? 1 : (versionBits == 2 ? 2 : 3);
                int layer = 4 - layerBits;
                int bitrate = bitrateKbps(mpegVersion, layer, bitrateIndex);
                int sampleRate = sampleRateHz(mpegVersion, sampleRateIndex);
                if (bitrate <= 0 || sampleRate <= 0)
                    continue;
                int padding = (b2 >> 1) & 1;
                int frameLength;
                int samplesPerFrame;
                if (layer == 1) {
                    frameLength = (12 * bitrate * 1000 / sampleRate + padding) * 4;
                    samplesPerFrame = 384;
                } else if (layer == 2) {
                    frameLength = 144 * bitrate * 1000 / sampleRate + padding;
                    samplesPerFrame = 1152;
                } else {
                    frameLength = (mpegVersion == 1 ? 144 : 72) * bitrate * 1000 / sampleRate + padding;
                    samplesPerFrame = mpegVersion == 1 ? 1152 : 576;
                }
                if (frameLength < 4)
                    continue;
                if (!skipFully(in, frameLength - 4))
                    break;
                frames++;
                durationSeconds += (double) samplesPerFrame / (double) sampleRate;
            }
        } catch (Throwable ignored) {
        }
        return new long[]{frames, Math.round(durationSeconds * 1000.0)};
    }

    private static int bitrateKbps(int mpegVersion, int layer, int index) {
        if (index < 0 || index > 15)
            return 0;
        if (mpegVersion == 1) {
            return switch (layer) {
                case 1 -> new int[]{0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448, 0}[index];
                case 2 -> new int[]{0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 0}[index];
                default -> new int[]{0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0}[index];
            };
        }
        return switch (layer) {
            case 1 -> new int[]{0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256, 0}[index];
            default -> new int[]{0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0}[index];
        };
    }

    private static int sampleRateHz(int mpegVersion, int index) {
        int[] base = switch (mpegVersion) {
            case 1 -> new int[]{44100, 48000, 32000};
            case 2 -> new int[]{22050, 24000, 16000};
            default -> new int[]{11025, 12000, 8000};
        };
        return index >= 0 && index < base.length ? base[index] : 0;
    }

    private static long scanWavDuration(Path path) {
        try (AudioInputStream stream = AudioSystem.getAudioInputStream(path.toFile())) {
            long frameLength = stream.getFrameLength();
            float frameRate = stream.getFormat().getFrameRate();
            if (frameLength > 0 && frameRate > 0f)
                return Math.round(frameLength / (double) frameRate * 1000.0);
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private static int readFully(InputStream in, byte[] buffer, int offset, int length) throws IOException {
        int total = 0;
        while (total < length) {
            int read = in.read(buffer, offset + total, length - total);
            if (read < 0)
                break;
            total += read;
        }
        return total;
    }

    private static boolean skipFully(InputStream in, long amount) throws IOException {
        long remaining = amount;
        byte[] scratch = null;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped > 0) {
                remaining -= skipped;
                continue;
            }
            if (scratch == null)
                scratch = new byte[4096];
            int read = in.read(scratch, 0, (int) Math.min(scratch.length, remaining));
            if (read < 0)
                return false;
            remaining -= read;
        }
        return true;
    }

    private static String message(Throwable error) {
        if (error == null)
            return "unknown error";
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }
}
