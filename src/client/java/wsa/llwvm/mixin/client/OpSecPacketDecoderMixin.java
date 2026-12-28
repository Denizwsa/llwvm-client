package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.codec.StreamCodec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.opsec.OpSecContext;

@Mixin(PacketDecoder.class)
public class OpSecPacketDecoderMixin {
    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(
            method = "decode",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/codec/StreamCodec;decode(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object opsec$wrapDecode(StreamCodec instance, Object buffer, Operation<Object> original) {
        boolean previous = OpSecContext.isDecodingPacket();
        OpSecContext.setDecodingPacket(true);
        try {
            return original.call(instance, buffer);
        } finally {
            OpSecContext.setDecodingPacket(previous);
        }
    }
}
