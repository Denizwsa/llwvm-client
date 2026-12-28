package wsa.llwvm.opsec;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.repository.KnownPack;
import wsa.llwvm.hacks.features.player.OpSec;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Runtime registry for mod ownership, whitelist checks, translations and keybinds. */
public final class OpSecRegistry {
    private OpSecRegistry() {}

    private static final Set<String> PLATFORM_MODS = Set.of("minecraft", "java", "fabricloader");
    private static final Set<String> VANILLA_CHANNEL_PATHS = Set.of("register", "unregister", "brand", "mco");
    private static final Pattern TOKEN_SPLIT = Pattern.compile("[,;\\s]+");

    private static final Set<String> vanillaTranslationKeys = ConcurrentHashMap.newKeySet();
    private static volatile Map<String, String> serverPackTranslations = Map.of();

    private static volatile Set<String> stagingVanillaKeys;
    private static volatile Map<String, String> stagingServerPackTranslations;

    private static final Map<String, String> translationKeyToMod = new ConcurrentHashMap<>();
    private static final Map<String, String> keybindToMod = new ConcurrentHashMap<>();
    private static final Map<String, String> shaderOwnerByNamespace = new ConcurrentHashMap<>();
    private static final Set<String> recordedChannels = ConcurrentHashMap.newKeySet();

    private static volatile boolean modScanDone;
    private static final Object MOD_SCAN_LOCK = new Object();

    // ==================== MOD / WHITELIST ====================

    public static void ensureModScan() {
        if (modScanDone) return;
        synchronized (MOD_SCAN_LOCK) {
            if (modScanDone) return;
            Map<String, String> keys = new HashMap<>();
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                String modId = mod.getMetadata().getId();
                if (PLATFORM_MODS.contains(modId)) continue;
                for (Path root : mod.getRootPaths()) {
                    Path assets = root.resolve("assets");
                    if (!Files.isDirectory(assets)) continue;
                    try (Stream<Path> namespaces = Files.list(assets)) {
                        namespaces.filter(Files::isDirectory).forEach(nsDir -> {
                            Path langDir = nsDir.resolve("lang");
                            if (!Files.isDirectory(langDir)) return;
                            Path enUs = langDir.resolve("en_us.json");
                            Path lang = enUs;
                            if (!Files.isRegularFile(lang)) {
                                try (Stream<Path> langFiles = Files.list(langDir)) {
                                    lang = langFiles.filter(Files::isRegularFile)
                                            .filter(p -> p.getFileName().toString().endsWith(".json"))
                                            .findFirst().orElse(null);
                                } catch (Exception ignored) {
                                    return;
                                }
                            }
                            if (lang == null || !Files.isRegularFile(lang)) return;
                            try (InputStreamReader reader = new InputStreamReader(
                                    Files.newInputStream(lang), StandardCharsets.UTF_8)) {
                                JsonElement parsed = JsonParser.parseReader(reader);
                                if (!parsed.isJsonObject()) return;
                                JsonObject obj = parsed.getAsJsonObject();
                                for (String key : obj.keySet()) {
                                    keys.putIfAbsent(key, modId);
                                }
                            } catch (Exception ignored) {
                            }
                        });
                    } catch (Exception ignored) {
                    }
                }
            }
            translationKeyToMod.putAll(keys);
            modScanDone = true;
        }
    }

    public static boolean isModWhitelisted(String modId) {
        if (modId == null) return false;
        String id = modId.toLowerCase(Locale.ROOT);
        if ("llwvm".equals(id)) return false;

        if (OpSec.spoofAsVanilla()) return false;
        if (!OpSec.whitelistEnabled()) return false;

        if (OpSec.customWhitelist()) {
            List<String> tokens = OpSec.whitelistEntries();
            if (tokens.contains(id)) return true;
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                String candidate = mod.getMetadata().getId().toLowerCase(Locale.ROOT);
                if (candidate.equals(id)) {
                    return tokens.contains(candidate);
                }
            }
            return false;
        }

        // AUTO: allow mods that registered at least one network channel (plus Fabric API).
        if ("fabric".equals(id) || "fabric-api".equals(id)) return true;
        return recordedChannels.contains(id);
    }

    public static void recordChannels(Collection<Identifier> channels) {
        if (channels == null) return;
        for (Identifier channel : channels) {
            if (channel == null) continue;
            String ns = channel.getNamespace();
            if (ns != null) recordedChannels.add(ns.toLowerCase(Locale.ROOT));
            String owner = resolveNamespaceOwner(ns);
            if (owner != null) recordedChannels.add(owner.toLowerCase(Locale.ROOT));
        }
    }

    private static String resolveNamespaceOwner(String namespace) {
        if (namespace == null) return null;
        String ns = namespace.toLowerCase(Locale.ROOT);
        if ("fabric".equals(ns)) return "fabric-api";
        var container = FabricLoader.getInstance().getModContainer(ns);
        if (container.isPresent()) return container.get().getMetadata().getId();
        // Token-boundary alias resolution: modId prefix of namespace (e.g. "jm" won't match, best effort).
        String best = null;
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            if (PLATFORM_MODS.contains(id)) continue;
            if (id.length() < 3 || !ns.startsWith(id.toLowerCase(Locale.ROOT))) continue;
            if (ns.length() == id.length() || "_-.".indexOf(ns.charAt(id.length())) >= 0) {
                if (best == null || id.length() > best.length()) best = id;
            }
        }
        return best != null ? best : ns;
    }

    // ==================== CHANNELS ====================

    public static boolean isWhitelistedChannel(Identifier channel) {
        if (channel == null) return false;
        String namespace = channel.getNamespace().toLowerCase(Locale.ROOT);
        String path = channel.getPath();

        if ("minecraft".equals(namespace)) {
            if (!VANILLA_CHANNEL_PATHS.contains(path)) {
                // Masquerading mod channel under minecraft: namespace.
                if (OpSec.spoofAsVanilla() || !OpSec.whitelistEnabled()) return false;
                String owner = resolveMasqueradingOwner(path);
                return owner != null && isModWhitelisted(owner);
            }
            if ("mco".equals(path)) return false; // match stock Fabric behaviour
            return true;
        }

        if ("llwvm".equals(namespace) || "opsec".equals(namespace)) return false;
        if (OpSec.spoofAsVanilla()) return false;
        if (!OpSec.whitelistEnabled()) return false;

        String owner = resolveNamespaceOwner(namespace);
        if (owner != null && isModWhitelisted(owner)) return true;
        return isModWhitelisted(namespace);
    }

    private static String resolveMasqueradingOwner(String path) {
        if (path == null || path.isEmpty()) return null;
        String p = path.toLowerCase(Locale.ROOT);
        String best = null;
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId().toLowerCase(Locale.ROOT);
            if (PLATFORM_MODS.contains(id) || id.length() < 3) continue;
            boolean matches = p.startsWith(id)
                    && (p.length() == id.length() || "_-./".indexOf(p.charAt(id.length())) >= 0);
            if (matches && (best == null || id.length() > best.length())) best = id;
        }
        return best;
    }

    // ==================== KNOWN PACKS ====================

    public static boolean isWhitelistedKnownPack(KnownPack pack) {
        if (pack == null) return false;
        if ("minecraft".equals(pack.namespace())) return true;
        if (OpSec.spoofAsVanilla()) return false;
        if (!OpSec.whitelistEnabled()) return false;
        String owner = resolveNamespaceOwner(pack.namespace());
        if (owner != null && isModWhitelisted(owner)) return true;
        return isModWhitelisted(pack.namespace());
    }

    // ==================== LANGUAGE ====================

    public static void beginLanguageReload() {
        stagingVanillaKeys = ConcurrentHashMap.newKeySet();
        stagingServerPackTranslations = new HashMap<>();
    }

    public static void recordVanillaKey(String key) {
        Set<String> staging = stagingVanillaKeys;
        if (staging != null && key != null) staging.add(key);
    }

    public static void recordServerPackTranslation(String key, String value) {
        Map<String, String> staging = stagingServerPackTranslations;
        if (staging != null && key != null) staging.put(key, value == null ? "" : value);
    }

    public static void commitLanguageReload() {
        if (stagingVanillaKeys != null) {
            vanillaTranslationKeys.clear();
            vanillaTranslationKeys.addAll(stagingVanillaKeys);
        }
        if (stagingServerPackTranslations != null) {
            serverPackTranslations = Map.copyOf(stagingServerPackTranslations);
        }
        stagingVanillaKeys = null;
        stagingServerPackTranslations = null;
        OpSecKeybindDefaults.reset();
    }

    public static boolean isVanillaTranslationKey(String key) {
        if (key == null) return false;
        if (vanillaTranslationKeys.contains(key)) return true;
        try {
            return Language.DEFAULT_INSTANCE.has(key);
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String serverPackTranslation(String key) {
        return key == null ? null : serverPackTranslations.get(key);
    }

    public static boolean isWhitelistedTranslationKey(String key) {
        if (key == null) return false;
        ensureModScan();
        String owner = translationKeyToMod.get(key);
        if (owner != null) return isModWhitelisted(owner);
        return false;
    }

    public static void recordTranslationKey(String key, String modId) {
        if (key == null || modId == null) return;
        translationKeyToMod.put(key, modId);
    }

    // ==================== KEYBINDS ====================

    public static void recordKeybind(String name, String modId) {
        if (name == null || modId == null) return;
        keybindToMod.put(name, modId);
    }

    public static boolean isWhitelistedKeybind(String name) {
        if (name == null) return false;
        String owner = keybindToMod.get(name);
        if (owner != null) return isModWhitelisted(owner);
        ensureModScan();
        owner = translationKeyToMod.get(name);
        if (owner != null) return isModWhitelisted(owner);
        if (name.startsWith("key.")) {
            String rest = name.substring(4);
            int dot = rest.indexOf('.');
            if (dot > 0) {
                String resolved = resolveNamespaceOwner(rest.substring(0, dot));
                return resolved != null && isModWhitelisted(resolved);
            }
        }
        return false;
    }

    // ==================== SHADERS ====================

    public static String resolveShaderOwner(String namespace) {
        if (namespace == null) return null;
        return shaderOwnerByNamespace.computeIfAbsent(namespace, ns -> {
            String rel = "assets/" + ns + "/shaders";
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                String id = mod.getMetadata().getId();
                if (PLATFORM_MODS.contains(id)) continue;
                for (Path root : mod.getRootPaths()) {
                    try {
                        if (Files.isDirectory(root.resolve(rel))) return id;
                    } catch (Exception ignored) {
                    }
                }
            }
            return "";
        }).isEmpty() ? null : shaderOwnerByNamespace.get(namespace);
    }

    public static boolean isServerPackShaderAllowed(String namespace) {
        if (namespace == null || "minecraft".equals(namespace)) return true;
        String owner = resolveShaderOwner(namespace);
        if (owner == null) return true;
        if (OpSec.spoofAsVanilla()) return false;
        if (!OpSec.whitelistEnabled()) return false;
        return isModWhitelisted(owner);
    }
}
