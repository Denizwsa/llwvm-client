package wsa.llwvm.events.features;

import wsa.llwvm.events.EventArgument;
import wsa.llwvm.events.EventListener;
import java.util.Objects;
import net.minecraft.network.protocol.Packet;

public class SendPacketEvent extends EventArgument {
    public Packet<?> packet;

    public SendPacketEvent(Packet<?> packet) {
        this.packet = packet;
    }

    @Override
    public void call(EventListener listener) {
        Objects.requireNonNull(listener).onSendPacket(this);
    }
}