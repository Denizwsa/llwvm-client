package gg.llwvm.mixin;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.event.Events;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public class ClientConnectionMixin {
    private static final ThreadLocal<Boolean> LLWVM_IN_SEND = ThreadLocal.withInitial(() -> false);

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void llwvm$onSend(Packet<?> packet, CallbackInfo ci) {
        if (LLWVM_IN_SEND.get()) return;
        Events.SendPacketEvent event = new Events.SendPacketEvent(packet);
        LlwvmClient.BUS.post(event);
        if (event.replacement() != null) {
            LLWVM_IN_SEND.set(true);
            try {
                ((Connection) (Object) this).send(event.replacement());
            } finally {
                LLWVM_IN_SEND.remove();
            }
            ci.cancel();
        } else if (event.isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"), cancellable = true)
    private void llwvm$onReceive(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        Events.ReceivePacketEvent event = new Events.ReceivePacketEvent(packet);
        LlwvmClient.BUS.post(event);
        if (event.isCancelled()) ci.cancel();
    }
}
