package gg.llwvm.feature.profile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.NotificationLog;
import gg.llwvm.gui.Hud;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import wsa.llwvm.Client;
import wsa.llwvm.hacks.features.render.Interface;
import wsa.llwvm.utils.ChatUtil;

/** Maps server hosts to module configs and applies them when joining. */
public final class ServerProfiles {
    public static final class Profile {
        public String pattern = "";
        public String config = "";

        public Profile() {}
        public Profile(String pattern, String config) {
            this.pattern = pattern;
            this.config = config;
        }
    }

    private static final class Data {
        boolean enabled = true;
        List<Profile> profiles = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Profile> PROFILES = new ArrayList<>();
    private static boolean enabled = true;
    private static boolean loaded;
    private static String lastHost;
    private static String pendingHost;
    private static String lastApplied;

    private ServerProfiles() {}

    private static File file() {
        return new File(Path.of("llwvm").toFile(), "server_profiles.json");
    }

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try (Reader reader = new FileReader(file())) {
            Data data = GSON.fromJson(reader, Data.class);
            if (data != null) {
                enabled = data.enabled;
                if (data.profiles != null) {
                    for (Profile p : data.profiles) {
                        if (p == null || p.pattern == null || p.pattern.isBlank() || p.config == null || p.config.isBlank()) continue;
                        p.pattern = cleanPattern(p.pattern);
                        PROFILES.add(p);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static synchronized void save() {
        try {
            File target = file();
            File parent = target.getParentFile();
            if (parent != null) parent.mkdirs();
            Data data = new Data();
            data.enabled = enabled;
            data.profiles = PROFILES;
            try (Writer writer = new FileWriter(target)) {
                GSON.toJson(data, writer);
            }
        } catch (Exception ignored) {
        }
    }

    public static synchronized List<Profile> all() {
        ensureLoaded();
        List<Profile> out = new ArrayList<>(PROFILES.size());
        for (Profile p : PROFILES) out.add(new Profile(p.pattern, p.config));
        return out;
    }

    public static synchronized boolean isEnabled() {
        ensureLoaded();
        return enabled;
    }

    public static synchronized void setEnabled(boolean on) {
        ensureLoaded();
        enabled = on;
        save();
    }

    public static synchronized void add(String pattern, String config) {
        ensureLoaded();
        String p = cleanPattern(pattern);
        String c = config == null ? "" : config.trim();
        if (p.isEmpty() || c.isEmpty()) return;
        PROFILES.removeIf(existing -> existing.pattern.equalsIgnoreCase(p));
        PROFILES.add(new Profile(p, c));
        save();
    }

    public static synchronized void remove(String pattern) {
        ensureLoaded();
        PROFILES.removeIf(p -> p.pattern.equalsIgnoreCase(cleanPattern(pattern)));
        save();
    }

    public static synchronized boolean hasPattern(String pattern) {
        ensureLoaded();
        String p = cleanPattern(pattern);
        return PROFILES.stream().anyMatch(x -> x.pattern.equalsIgnoreCase(p));
    }

    public static synchronized Profile match(String host) {
        ensureLoaded();
        String h = cleanHost(host);
        if (h.isEmpty()) return null;
        for (Profile p : PROFILES) {
            if (matches(p.pattern, h)) return new Profile(p.pattern, p.config);
        }
        return null;
    }

    public static synchronized String pendingHost() {
        return pendingHost;
    }

    public static synchronized String lastApplied() {
        return lastApplied;
    }

    public static String currentHost() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return "";
        try {
            ServerData server = mc.getCurrentServer();
            if (server == null || server.ip == null) return "";
            return cleanHost(server.ip);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String cleanHost(String raw) {
        if (raw == null) return "";
        String h = raw.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[")) {
            int end = h.indexOf(']');
            if (end > 0) return h.substring(1, end);
        }
        int colon = h.lastIndexOf(':');
        if (colon > 0 && h.indexOf(':') == colon) h = h.substring(0, colon);
        return h;
    }

    private static String cleanPattern(String raw) {
        String p = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (p.startsWith("*.")) return p;
        return cleanHost(p);
    }

    public static boolean matches(String pattern, String host) {
        String p = cleanPattern(pattern);
        String h = cleanHost(host);
        if (p.isEmpty() || h.isEmpty()) return false;
        if (p.equals(h)) return true;
        if (p.startsWith("*.")) {
            String suffix = p.substring(1);
            return h.endsWith(suffix) || h.equals(p.substring(2));
        }
        if (p.contains("*")) {
            String regex = "\\Q" + p.replace("*", "\\E.*\\Q") + "\\E";
            return h.matches(regex);
        }
        return false;
    }

    /** Called each player tick; detects server joins and applies the matching config. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            lastHost = null;
            return;
        }
        String host = currentHost();
        if (host.isEmpty()) {
            lastHost = null;
            return;
        }
        if (host.equals(lastHost)) return;
        lastHost = host;
        ensureLoaded();
        if (!enabled) {
            pendingHost = null;
            return;
        }
        Profile profile = match(host);
        if (profile != null) {
            pendingHost = null;
            if (apply(profile.config)) {
                lastApplied = profile.config;
                String msg = "Profile applied: " + profile.config;
                Hud.notify("Server Profile", profile.config + " (" + host + ")", true);
            }
        } else {
            pendingHost = host;
            String msg = "No profile for " + host + " - open ClickGUI > PROFILES to assign";
            Hud.notify("No server profile", host, false);
            try {
                ChatUtil.printModifiedChat(Component.literal("Llwvm \u00b7 " + msg));
            } catch (Exception ignored) {
            }
        }
    }

    /** Applies a local module config; returns false when the file is missing. */
    public static boolean apply(String configName) {
        if (configName == null || configName.isBlank()) return false;
        if (Client.configManager == null) return false;
        File f = new File(new File(Client.configManager.BASE_DIR, "module_configs"), configName + ".json");
        if (!f.isFile()) return false;
        Hud.suppressModuleToasts(1500L);
        Client.configManager.loadConfig(configName, false);
        Interface.reloadSortedModules();
        return true;
    }

    /** Saves the given config as the profile for the server currently connected. */
    public static String assignCurrent(String configName) {
        String host = currentHost();
        if (host.isEmpty()) return "Join a server first";
        String cfg = configName == null ? "" : configName.trim();
        if (cfg.isEmpty()) return "Config name is empty";
        add(host, cfg);
        pendingHost = null;
        return "Bound " + host + " -> " + cfg;
    }

    public static synchronized void importState(Data data) {
        // reserved for future sharing
    }
}
