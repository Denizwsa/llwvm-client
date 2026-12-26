package gg.llwvm.module;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.util.Random;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.server.level.ParticleStatus;

/** Brand / resource pack / client information spoofing, ported from 1.21.11. */
public final class ClientSpoofer extends Module {
    private static final String[] LANGUAGES = {"en_gb", "en_ca", "en_au", "en_us"};

    private final Setting.Bool brandSpoofer = bool("Brand Spoofer", true);
    private final Setting.Bool customBrand = bool("Custom Brand", false);
    private final Setting.Text brandString = add(new Setting.Text("Brand String", "NerdClient"));
    private final Setting.Bool packSpoofer = bool("Pack Spoofer", false);
    private final Setting.Bool incognito = bool("Incognito", false);
    private final Setting.Bool spoofSkinLayers = bool("Spoof Skin Layers", false);

    public ClientSpoofer() {
        super("ClientSpoofer", Category.COMBAT, 0);
        keybind.visible = false;
        setEnabled(true);
    }

    @Override protected void onEnable() {
        if (incognito.get()) resendClientInformation();
    }

    @Override protected void onDisable() {
        if (incognito.get()) resendClientInformation();
    }

    private static void resendClientInformation() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) mc.options.broadcastOptions();
    }

    @Subscribe(priority = 50)
    public void onSendPacket(Events.SendPacketEvent event) {
        if (brandSpoofer.get()
                && event.packet instanceof ServerboundCustomPayloadPacket payload
                && payload.payload() instanceof BrandPayload) {
            event.replace(new ServerboundCustomPayloadPacket(
                    new BrandPayload(customBrand.get() ? brandString.get() : "vanilla")));
        }
        if (incognito.get() && event.packet instanceof ServerboundClientInformationPacket info) {
            event.replace(new ServerboundClientInformationPacket(spoof(info.information())));
        }
        if (packSpoofer.get() && event.packet instanceof ServerboundResourcePackPacket) {
            event.cancel();
        }
    }

    @Subscribe(priority = 50)
    public void onReceivePacket(Events.ReceivePacketEvent event) {
        // Runs on the Netty thread: only touch packet/cancel state, never player state.
        if (!packSpoofer.get() || !(event.packet instanceof ClientboundResourcePackPushPacket pack)) return;
        event.cancel();
        UUID id = pack.id();
        Minecraft.getInstance().execute(() -> {
            var conn = Minecraft.getInstance().getConnection();
            if (conn == null) return;
            conn.send(new ServerboundResourcePackPacket(id, ServerboundResourcePackPacket.Action.ACCEPTED));
            conn.send(new ServerboundResourcePackPacket(id, ServerboundResourcePackPacket.Action.DOWNLOADED));
            conn.send(new ServerboundResourcePackPacket(id, ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        });
    }

    private ClientInformation spoof(ClientInformation original) {
        Minecraft mc = Minecraft.getInstance();
        UUID id = mc.getUser().getProfileId();
        if (id == null) id = UUID.nameUUIDFromBytes(mc.getUser().getName().getBytes());
        Random random = new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits()
                ^ mc.getUser().getName().hashCode());
        String language = LANGUAGES[random.nextInt(LANGUAGES.length)];
        int viewDistance = Math.max(2, Math.min(32, original.viewDistance() + random.nextInt(6)));
        int skinParts = 0;
        for (net.minecraft.world.entity.player.PlayerModelPart part : net.minecraft.world.entity.player.PlayerModelPart.values()) {
            if (random.nextBoolean()) skinParts |= part.getMask();
        }
        return new ClientInformation(language, viewDistance, original.chatVisibility(), original.chatColors(),
                spoofSkinLayers.get() ? skinParts : original.modelCustomisation(), original.mainHand(),
                original.textFilteringEnabled(), original.allowsListing(), original.particleStatus());
    }
}
