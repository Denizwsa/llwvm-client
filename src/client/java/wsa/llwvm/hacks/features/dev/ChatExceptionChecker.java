package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.input.Keys;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

public class ChatExceptionChecker extends Module {

    public ChatExceptionChecker() {
        super("Chat Exception Checker", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        Packet<?> packet = event.packet;

        if (packet instanceof ClientboundSystemChatPacket && !((ClientboundSystemChatPacket) packet).overlay()) {
            ChatUtil.printChat(((ClientboundSystemChatPacket) packet).content().getString());
            event.cancel();
        }
    }
}
