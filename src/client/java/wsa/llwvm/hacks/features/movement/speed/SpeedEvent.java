package wsa.llwvm.hacks.features.movement.speed;

import wsa.llwvm.events.features.*;
import wsa.llwvm.utils.IMinecraft;

public interface SpeedEvent extends IMinecraft {
    String getName();
    void onUpdate(UpdateEvent event);
    void onMotion(MotionEvent event);
    void onMove(MoveEvent event);
    void onTick(TickEvent event);
    void onSendPacket(SendPacketEvent event);
    void onReceivedPacket(ReceivedPacketEvent event);
}
