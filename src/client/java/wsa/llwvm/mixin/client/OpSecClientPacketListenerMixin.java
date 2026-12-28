package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.arguments.ArgumentSignatures;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.chat.SignedMessageBody;
import net.minecraft.network.chat.SignedMessageChain;
import net.minecraft.network.chat.SignableCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;

/** Prevents the chat signing chain from advancing when signing is Off. */
@Mixin(ClientPacketListener.class)
public class OpSecClientPacketListenerMixin {
    @WrapOperation(
            method = "sendChat",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/chat/SignedMessageChain$Encoder;pack(Lnet/minecraft/network/chat/SignedMessageBody;)Lnet/minecraft/network/chat/MessageSignature;"))
    private MessageSignature opsec$skipSigningEncoder(
            SignedMessageChain.Encoder encoder, SignedMessageBody body, Operation<MessageSignature> original) {
        if (OpSec.signingOff()) return null;
        return original.call(encoder, body);
    }

    @WrapOperation(
            method = "sendCommand",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/commands/arguments/ArgumentSignatures;signCommand(Lnet/minecraft/network/chat/SignableCommand;Lnet/minecraft/commands/arguments/ArgumentSignatures$Signer;)Lnet/minecraft/commands/arguments/ArgumentSignatures;"))
    private ArgumentSignatures opsec$skipCommandSigning(
            SignableCommand<?> command, ArgumentSignatures.Signer signer, Operation<ArgumentSignatures> original) {
        if (OpSec.signingOff()) return ArgumentSignatures.EMPTY;
        return original.call(command, signer);
    }
}
