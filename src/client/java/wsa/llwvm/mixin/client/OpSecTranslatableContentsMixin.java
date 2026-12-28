package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.opsec.OpSecAlerts;
import wsa.llwvm.opsec.OpSecFromPacketAccess;
import wsa.llwvm.opsec.OpSecRegistry;

@Mixin(TranslatableContents.class)
public abstract class OpSecTranslatableContentsMixin implements OpSecFromPacketAccess {
    @Shadow @Final private String key;
    @Shadow @Final private String fallback;
    @Unique private boolean opsec$fromPacket;
    @Unique private boolean opsec$reported;
    @Unique private static final String OPSEC_ALLOW_ORIGINAL = "\0__opsec_allow__";

    @Override
    public void opsec$setFromPacket() {
        this.opsec$fromPacket = true;
    }

    @WrapOperation(
            method = "decompose",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/locale/Language;getOrDefault(Ljava/lang/String;)Ljava/lang/String;"))
    private String opsec$wrapGetOrDefault(Language instance, String id, Operation<String> original) {
        String result = opsec$handleLookup(id, id);
        return result == OPSEC_ALLOW_ORIGINAL ? original.call(instance, id) : result;
    }

    @WrapOperation(
            method = "decompose",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/locale/Language;getOrDefault(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"))
    private String opsec$wrapGetOrDefaultWithFallback(
            Language instance, String keyArg, String defaultValue, Operation<String> original) {
        String result = opsec$handleLookup(keyArg, defaultValue);
        return result == OPSEC_ALLOW_ORIGINAL ? original.call(instance, keyArg, defaultValue) : result;
    }

    @Unique
    private String opsec$handleLookup(String translationKey, String defaultValue) {
        if (!this.opsec$fromPacket) return OPSEC_ALLOW_ORIGINAL;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.hasSingleplayerServer()) return OPSEC_ALLOW_ORIGINAL;
        if (!OpSec.translationProtectionEnabled()) return OPSEC_ALLOW_ORIGINAL;
        if (OpSecRegistry.isVanillaTranslationKey(translationKey)) return OPSEC_ALLOW_ORIGINAL;
        if (!OpSec.spoofAsVanilla() && OpSecRegistry.isWhitelistedTranslationKey(translationKey)) {
            return OPSEC_ALLOW_ORIGINAL;
        }
        if (!opsec$reported) {
            opsec$reported = true;
            OpSecAlerts.alert("translation-probe", "Blocked translation key probe from server: " + translationKey);
        }
        String packValue = OpSecRegistry.serverPackTranslation(translationKey);
        return packValue != null ? packValue : defaultValue;
    }
}
