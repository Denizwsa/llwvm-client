package wsa.llwvm.mixin.client;

import net.fabricmc.fabric.impl.networking.AbstractChanneledNetworkAddon;
import net.fabricmc.fabric.impl.networking.client.ClientConfigurationNetworkAddon;
import net.fabricmc.fabric.impl.networking.client.ClientPlayNetworkAddon;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.hacks.features.player.OpSec;

/**
 * Inbound dispatch stage of the channel-fingerprint defense. A payload that
 * decoded as vanilla DiscardedPayload must not be dispatched to a registered
 * Fabric receiver; returning false makes Fabric fall through to vanilla's
 * silent-ignore path.
 */
@Mixin(value = AbstractChanneledNetworkAddon.class, remap = false)
public class OpSecAbstractChanneledNetworkAddonMixin {
    @Inject(
            method = "handle(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void opsec$dropInboundModChannel(
            CustomPacketPayload payload, CallbackInfoReturnable<Boolean> cir) {
        Object self = this;
        if (!(self instanceof ClientConfigurationNetworkAddon) && !(self instanceof ClientPlayNetworkAddon)) {
            return;
        }
        if (payload == null) return;
        Identifier id = payload.type().id();
        if (OpSec.shouldDropInboundChannel(id)) cir.setReturnValue(false);
    }
}
