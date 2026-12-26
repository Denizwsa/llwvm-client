package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.input.Keys;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

public class NoMoreAutism extends Module {

    public NoMoreAutism() {
        super("No More Autism", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    private final Set<String> nWords = new HashSet<>(Set.of(
            "skid",
            "nightx",
            "nigga",
            "sex",
            "sigma",
            "fake",
            "nigger",
            "life",
            "money",
            "spend",
            "generated"
    ));

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        Packet<?> packet = event.packet;

        if (packet instanceof ClientboundSystemChatPacket(net.minecraft.network.chat.Component content, boolean overlay) && !overlay && nWords.contains(content.getString().toLowerCase(Locale.ROOT))) {
            Client.notificationManager.addNotification("We saved you (It took $1000 from KRS AI data center)", "Removed N-Words!");
            event.cancel();
        }
    }
}
