package wsa.llwvm.mixin.injector;

import wsa.llwvm.Client;
import wsa.llwvm.events.EventManager;
import wsa.llwvm.events.features.ModifyPacketEvent;
import wsa.llwvm.events.features.SendPacketEvent;
import wsa.llwvm.utils.packet.MovePlayerPacketFixer;
import wsa.llwvm.utils.packet.PacketUtil;
import wsa.llwvm.utils.packet.ServerPositionTracker;
import wsa.llwvm.utils.network.IConnection;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import wsa.llwvm.opsec.OpSecLocalAddress;
import wsa.llwvm.opsec.OpSecTrackPack;

import javax.crypto.Cipher;
import java.net.InetSocketAddress;

@Mixin(Connection.class)
public abstract class ConnectionMixin implements IConnection {

    @Unique
    private boolean krs$encrypted;

    @Shadow
    public abstract void send(Packet<?> packet, @Nullable ChannelFutureListener listener);

    @Inject(method = "setEncryptionKey", at = @At("RETURN"))
    private void krs$trackEncryption(Cipher decryptingCipher, Cipher encryptingCipher, CallbackInfo ci) {
        krs$encrypted = true;
    }

    @Inject(method = "channelActive", at = @At("HEAD"))
    private void krs$trackServerAddress(ChannelHandlerContext context, CallbackInfo ci) {
        OpSecTrackPack.reset();
        try {
            if (context.channel() != null && context.channel().remoteAddress() instanceof InetSocketAddress inet
                    && inet.getAddress() != null) {
                OpSecLocalAddress.serverAddress = inet.getAddress().getHostAddress();
            } else {
                OpSecLocalAddress.serverAddress = null;
            }
        } catch (Exception ignored) {
            OpSecLocalAddress.serverAddress = null;
        }
    }

    @Inject(method = "channelInactive", at = @At("HEAD"))
    private void krs$clearServerAddress(ChannelHandlerContext context, CallbackInfo ci) {
        OpSecLocalAddress.serverAddress = null;
    }

    @Override
    public boolean krs$isEncrypted() {
        return krs$encrypted;
    }

    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V")
    private void modifyPacket(Packet<?> packet, @Nullable ChannelFutureListener listener, Operation<Void> original) {
        EventManager eventManager = Client.eventManager;
        if (eventManager == null || packet == null || !eventManager.hasListeners(ModifyPacketEvent.class)) {
            if (packet != null && Client.rotationManager != null)
                Client.rotationManager.recordOutgoingRotation(packet);
            if (packet != null) {
                ServerPositionTracker.recordOutgoing(packet);
                MovePlayerPacketFixer.beforeSend(this, packet, extra -> original.call(extra, null));
                original.call(packet, listener);
            }
            return;
        }

        final ModifyPacketEvent event = new ModifyPacketEvent(packet);
        eventManager.call(event);
        if (event.isCancelled() || event.packet == null)
            return;

        if (Client.rotationManager != null)
            Client.rotationManager.recordOutgoingRotation(event.packet);
        ServerPositionTracker.recordOutgoing(event.packet);

        MovePlayerPacketFixer.beforeSend(this, event.packet, extra -> original.call(extra, null));
        original.call(event.packet, listener);
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void sendPacketEvent(Packet<?> packet, final CallbackInfo ci) {
        if (PacketUtil.consumeSilentPacket(packet)) {
            return;
        }

        EventManager eventManager = Client.eventManager;
        if (eventManager == null || packet == null || !eventManager.hasListeners(SendPacketEvent.class))
            return;

        final SendPacketEvent event = new SendPacketEvent(packet);
        eventManager.call(event);
        ci.cancel();

        if (!event.isCancelled() && event.packet != null) {
            this.send(event.packet, (ChannelFutureListener) null);
        }
    }

    @Inject(method = "genericsFtw", at = @At("HEAD"))
    @SuppressWarnings("unchecked")
    private static void scheduleClientboundPacket(Packet<?> packet, PacketListener listener, CallbackInfo ci) {
        if (!(listener instanceof ClientGamePacketListener gameListener) || packet == null)
            return;

        Packet<ClientGamePacketListener> typedPacket = (Packet<ClientGamePacketListener>) packet;
        PacketUtils.ensureRunningOnSameThread(typedPacket, gameListener, Minecraft.getInstance().packetProcessor());
    }

}
