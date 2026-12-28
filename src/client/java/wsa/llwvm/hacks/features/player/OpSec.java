package wsa.llwvm.hacks.features.player;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.commands.arguments.ArgumentSignatures;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.resources.Identifier;
import wsa.llwvm.events.features.ModifyPacketEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.opsec.OpSecAlerts;
import wsa.llwvm.opsec.OpSecLocalAddress;
import wsa.llwvm.opsec.OpSecRegistry;
import wsa.llwvm.opsec.OpSecTrackPack;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ListValue;
import wsa.llwvm.utils.value.TextValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Anti-fingerprinting / privacy protection ported from OpSec.
 * Spoofs client brand and mod channels, protects translation/keybind probes,
 * blocks local resource-pack URLs, isolates pack cache, strips server-pack
 * visuals/audio (optionally), disables telemetry and can strip chat signatures.
 */
public class OpSec extends Module {

    private static final String[] WHITELIST_MODES = {"Auto", "Custom"};
    private static final String[] SIGNING_MODES = {"Sign", "Off"};
    private static final String[] PACK_STRIP_MODES = {"Manual", "Ask", "Always on"};

    @Setting
    private static final BooleanValue spoofAsVanilla = new BooleanValue("Spoof as vanilla", false);

    @Setting
    private static final ListValue whitelistMode = new ListValue(
            "Whitelist", WHITELIST_MODES, "Auto", () -> !spoofAsVanilla.get());

    @Setting
    private static final TextValue whitelistedMods = new TextValue(
            "Whitelisted mods", "",
            () -> !spoofAsVanilla.get() && "Custom".equalsIgnoreCase(whitelistMode.get()));

    @Setting
    private static final ListValue signingMode = new ListValue("Chat signing", SIGNING_MODES, "Sign");

    @Setting
    private static final BooleanValue disableTelemetry = new BooleanValue("Disable telemetry", true);

    @Setting
    private static final BooleanValue isolatePackCache = new BooleanValue("Isolate pack cache", true);

    @Setting
    private static final BooleanValue blockLocalPackUrls = new BooleanValue("Block local pack URLs", true);

    @Setting
    private static final BooleanValue stripModShaders = new BooleanValue("Strip mod shaders", true);

    @Setting
    private static final ListValue packStripMode = new ListValue(
            "Server pack strip", PACK_STRIP_MODES, "Manual");

    @Setting
    private static final BooleanValue translationProtection = new BooleanValue("Translation protection", true);

    @Setting
    private static final BooleanValue fakeDefaultKeybinds = new BooleanValue("Fake default keybinds", true);

    @Setting
    private static final BooleanValue showAlerts = new BooleanValue("Show alerts", true);

    @Setting
    private static final BooleanValue showToasts = new BooleanValue("Show toasts", true);

    public OpSec() {
        super("OpSec", ModuleCategory.Player, Keys.KEY_UNKNOWN, true, false);
    }

    @Override
    public String description() {
        return "Anti-fingerprinting: brand, channels, packs, translations, telemetry";
    }

    @Override
    public void onEnable() {
        OpSecRegistry.ensureModScan();
    }

    @Override
    public void onDisable() {
        OpSecTrackPack.reset();
    }

    public static boolean isActive() {
        return ModuleManager.getModuleState(OpSec.class);
    }

    // ==================== SETTINGS / GATES ====================

    public static boolean spoofAsVanilla() {
        return isActive() && spoofAsVanilla.get();
    }

    public static boolean isVanillaMode() {
        return spoofAsVanilla();
    }

    public static boolean isFabricMode() {
        return isActive() && !spoofAsVanilla.get();
    }

    public static boolean shouldDropInboundChannel(Identifier channel) {
        if (channel == null) return false;
        if ("minecraft".equals(channel.getNamespace())) return false;
        if (isVanillaMode()) return true;
        return isFabricMode() && !OpSecRegistry.isWhitelistedChannel(channel);
    }

    public static boolean shouldSpoofBrand() {
        return spoofAsVanilla();
    }

    public static String effectiveBrand() {
        return "vanilla";
    }

    public static boolean shouldFilterChannels() {
        return isActive();
    }

    public static boolean whitelistEnabled() {
        return isActive() && !spoofAsVanilla();
    }

    public static boolean customWhitelist() {
        return whitelistEnabled() && "Custom".equalsIgnoreCase(whitelistMode.get());
    }

    public static List<String> whitelistEntries() {
        String raw = whitelistedMods.get();
        if (raw == null || raw.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String part : raw.split("[,;\\s]+")) {
            String token = part.trim().toLowerCase(Locale.ROOT);
            if (!token.isEmpty()) out.add(token);
        }
        return out;
    }

    public static boolean signingOff() {
        return isActive() && "Off".equalsIgnoreCase(signingMode.get());
    }

    public static boolean telemetryDisabled() {
        if (ModuleManager.getModule(OpSec.class) == null) {
            // Telemetry sessions are created during early Minecraft construction,
            // before module configs have been applied. Respect the default setting.
            return disableTelemetry.get();
        }
        return isActive() && disableTelemetry.get();
    }

    public static boolean isolatePackCache() {
        return isActive() && isolatePackCache.get();
    }

    public static boolean blockLocalPackUrls() {
        return isActive() && blockLocalPackUrls.get();
    }

    public static boolean stripModShaders() {
        return isActive() && stripModShaders.get();
    }

    public static boolean stripServerPackContent() {
        if (!isActive()) return false;
        String mode = packStripMode.get();
        return "Ask".equalsIgnoreCase(mode) || "Always on".equalsIgnoreCase(mode);
    }

    public static boolean shouldWrapServerPacks() {
        return stripServerPackContent() || stripModShaders();
    }

    public static boolean translationProtectionEnabled() {
        return isActive() && translationProtection.get();
    }

    public static boolean fakeDefaultKeybinds() {
        return isActive() && fakeDefaultKeybinds.get();
    }

    public static boolean alertsEnabled() {
        return isActive() && showAlerts.get();
    }

    public static boolean toastsEnabled() {
        return isActive() && showToasts.get();
    }

    // ==================== ADAPTERS ====================

    public static boolean isWhitelistedChannel(Identifier channel) {
        if (channel == null) return false;
        return OpSecRegistry.isWhitelistedChannel(channel);
    }

    public static boolean isWhitelistedMod(String modId) {
        return OpSecRegistry.isModWhitelisted(modId);
    }

    public static boolean isWhitelistedKeybind(String name) {
        return OpSecRegistry.isWhitelistedKeybind(name);
    }

    public static boolean isWhitelistedTranslationKey(String key) {
        return OpSecRegistry.isWhitelistedTranslationKey(key);
    }

    public static boolean isVanillaTranslationKey(String key) {
        return OpSecRegistry.isVanillaTranslationKey(key);
    }

    public static String serverPackTranslation(String key) {
        return OpSecRegistry.serverPackTranslation(key);
    }

    public static boolean isServerPackShaderAllowed(String namespace) {
        return OpSecRegistry.isServerPackShaderAllowed(namespace);
    }

    // ==================== PACKET HANDLING ====================

    @Override
    public void onModifyPacket(ModifyPacketEvent event) {
        Packet<?> packet = event.packet;
        if (packet == null) return;

        if (packet instanceof ServerboundChatPacket chat && signingOff()) {
            event.packet = new ServerboundChatPacket(
                    chat.message(), chat.timeStamp(), chat.salt(), Optional.empty(), chat.lastSeenMessages());
            return;
        }

        if (packet instanceof ServerboundChatCommandSignedPacket signedCommand && signingOff()) {
            event.packet = new ServerboundChatCommandSignedPacket(
                    signedCommand.command(), signedCommand.timeStamp(), signedCommand.salt(),
                    ArgumentSignatures.EMPTY, signedCommand.lastSeenMessages());
            return;
        }

        if (!(packet instanceof ServerboundCustomPayloadPacket customPayload)) return;
        CustomPacketPayload payload = customPayload.payload();
        Identifier payloadId = payload.type().id();

        if (payload instanceof BrandPayload) {
            if (spoofAsVanilla()) {
                event.packet = new ServerboundCustomPayloadPacket(new BrandPayload(effectiveBrand()));
            }
            return;
        }

        if (!shouldFilterChannels()) return;

        if (payload instanceof net.fabricmc.fabric.impl.networking.RegistrationPayload registration) {
            OpSecRegistry.recordChannels(registration.channels());
            if (spoofAsVanilla()) {
                event.cancel();
                return;
            }
            if (whitelistEnabled()) {
                List<Identifier> filtered = new ArrayList<>();
                for (Identifier channel : registration.channels()) {
                    if (OpSecRegistry.isWhitelistedChannel(channel)) filtered.add(channel);
                }
                if (filtered.isEmpty()) {
                    event.cancel();
                    return;
                }
                if (filtered.size() != registration.channels().size()) {
                    net.fabricmc.fabric.impl.networking.RegistrationPayload replacement =
                            new net.fabricmc.fabric.impl.networking.RegistrationPayload(registration.type(), filtered);
                    event.packet = new ServerboundCustomPayloadPacket(replacement);
                }
            }
            return;
        }

        if (spoofAsVanilla()) {
            event.cancel();
            return;
        }

        if (whitelistEnabled() && !OpSecRegistry.isWhitelistedChannel(payloadId)) {
            event.cancel();
        }
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        Packet<?> packet = event.packet;
        if (packet == null) return;

        if (packet instanceof ClientboundResourcePackPushPacket push) {
            if (!isActive()) return;
            OpSecTrackPack.recordRequest(push.url(), push.hash());
            if (OpSecTrackPack.isFingerprinting() && OpSecTrackPack.consumeNotifyPatternOnce()) {
                OpSecAlerts.alert("trackpack-pattern", "Server is fingerprinting resource-pack requests (TrackPack pattern)");
            }
            if (blockLocalPackUrls() && OpSecLocalAddress.shouldBlockPackUrl(push.url())) {
                OpSecAlerts.alert("local-url:" + push.url(),
                        "Blocked resource pack connection to local address: " + push.url());
            }
            return;
        }

        if (!(packet instanceof ClientboundCustomPayloadPacket customPayload)) return;
        if (!shouldFilterChannels()) return;

        CustomPacketPayload payload = customPayload.payload();
        Identifier payloadId = payload.type().id();
        if ("minecraft".equals(payloadId.getNamespace())) return;

        if (spoofAsVanilla() || (whitelistEnabled() && !OpSecRegistry.isWhitelistedChannel(payloadId))) {
            event.cancel();
        }
    }
}
