package wsa.llwvm.opsec;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** Detects TrackPack-style resource-pack fingerprinting bursts. */
public final class OpSecTrackPack {
    private OpSecTrackPack() {}

    private record RequestRecord(String url, String hash, long timestamp) {}

    private static final long DETECTION_WINDOW_MS = 5000L;
    private static final int MAX_RECENT_REQUESTS = 100;
    private static final int MAX_UNIQUE = 50;
    private static final int FINGERPRINT_THRESHOLD = 10;
    private static final int UNIQUE_HASH_THRESHOLD = 3;
    private static final double HASHES_PER_URL_THRESHOLD = 3.0;

    private static final Deque<RequestRecord> recentRequests = new ArrayDeque<>();
    private static final Set<String> uniqueHashes = new HashSet<>();
    private static final Set<String> uniqueUrls = new HashSet<>();
    private static final Object LOCK = new Object();
    private static final AtomicBoolean notifiedPatternOnce = new AtomicBoolean(false);

    public static void recordRequest(String url, String hash) {
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            while (!recentRequests.isEmpty()
                    && (now - recentRequests.peekFirst().timestamp > DETECTION_WINDOW_MS
                    || recentRequests.size() >= MAX_RECENT_REQUESTS)) {
                recentRequests.pollFirst();
            }
            if (recentRequests.isEmpty()) {
                uniqueHashes.clear();
                uniqueUrls.clear();
            }
            if (hash != null && !hash.isEmpty()) {
                if (uniqueHashes.size() >= MAX_UNIQUE) uniqueHashes.clear();
                uniqueHashes.add(hash);
            }
            if (url != null && !url.isEmpty()) {
                if (uniqueUrls.size() >= MAX_UNIQUE) uniqueUrls.clear();
                uniqueUrls.add(url);
            }
            recentRequests.addLast(new RequestRecord(url, hash, now));
        }
    }

    public static boolean isFingerprinting() {
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            long count = recentRequests.stream()
                    .filter(r -> now - r.timestamp < DETECTION_WINDOW_MS)
                    .count();
            if (count < FINGERPRINT_THRESHOLD) return false;
            int hashes = uniqueHashes.size();
            int urls = Math.max(uniqueUrls.size(), 1);
            return hashes >= UNIQUE_HASH_THRESHOLD
                    && (double) hashes / urls >= HASHES_PER_URL_THRESHOLD;
        }
    }

    public static boolean consumeNotifyPatternOnce() {
        return notifiedPatternOnce.compareAndSet(false, true);
    }

    public static void reset() {
        synchronized (LOCK) {
            recentRequests.clear();
            uniqueHashes.clear();
            uniqueUrls.clear();
        }
        notifiedPatternOnce.set(false);
    }
}
