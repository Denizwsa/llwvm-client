package gg.llwvm.core;

import java.util.ArrayList;
import java.util.List;

/** Ring buffer of everything announced by the client, for the history panel. */
public final class NotificationLog {
    public record Entry(long time, String title, String message, boolean ok) {}

    private static final int MAX = 80;
    private static final List<Entry> ENTRIES = new ArrayList<>();

    private NotificationLog() {}

    public static synchronized void add(String title, String message, boolean ok) {
        String t = title == null ? "" : title.trim();
        String m = message == null ? "" : message.trim();
        if (t.isEmpty() && m.isEmpty()) return;
        ENTRIES.add(0, new Entry(System.currentTimeMillis(), t, m, ok));
        while (ENTRIES.size() > MAX) ENTRIES.remove(ENTRIES.size() - 1);
    }

    public static synchronized List<Entry> all() {
        return new ArrayList<>(ENTRIES);
    }

    public static synchronized void clear() {
        ENTRIES.clear();
    }

    public static synchronized int unread() {
        return ENTRIES.size();
    }
}
