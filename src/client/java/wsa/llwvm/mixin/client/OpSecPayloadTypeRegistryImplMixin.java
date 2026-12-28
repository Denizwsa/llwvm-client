package wsa.llwvm.mixin.client;

import net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.opsec.OpSecContext;

/**
 * Inbound channel-fingerprint defense at the decode stage.
 * Returning null makes Fabric fall back to vanilla's DiscardedPayload instead of
 * decoding with a strict mod codec, which would betray Fabric's presence.
 */
@Mixin(value = PayloadTypeRegistryImpl.class, remap = false)
public class OpSecPayloadTypeRegistryImplMixin {
    @Inject(
            method = "get(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload$TypeAndCodec;",
            at = @At("HEAD"),
            cancellable = true)
    private void opsec$gateInboundChannel(
            Identifier id, CallbackInfoReturnable<CustomPacketPayload.TypeAndCodec<?, ?>> cir) {
        if (opsec$shouldGate(id)) cir.setReturnValue(null);
    }

    @Inject(
            method = "get(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload$TypeAndCodec;",
            at = @At("HEAD"),
            cancellable = true)
    private void opsec$gateInboundChannelDecode(
            Identifier id, boolean allowDecodePredicate,
            CallbackInfoReturnable<CustomPacketPayload.TypeAndCodec<?, ?>> cir) {
        if (opsec$shouldGate(id)) cir.setReturnValue(null);
    }

    private boolean opsec$shouldGate(Identifier id) {
        if (id == null || !OpSecContext.isDecodingPacket()) return false;
        PayloadTypeRegistryImpl<?> self = (PayloadTypeRegistryImpl<?>) (Object) this;
        if (self.getFlow() != PacketFlow.CLIENTBOUND) return false;
        return OpSec.shouldDropInboundChannel(id);
    }
}
