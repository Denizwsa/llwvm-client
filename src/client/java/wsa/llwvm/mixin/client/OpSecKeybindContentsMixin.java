package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.KeybindContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.opsec.OpSecAlerts;
import wsa.llwvm.opsec.OpSecFromPacketAccess;
import wsa.llwvm.opsec.OpSecKeybindDefaults;
import wsa.llwvm.opsec.OpSecRegistry;

import java.util.function.Supplier;

@Mixin(KeybindContents.class)
public class OpSecKeybindContentsMixin implements OpSecFromPacketAccess {
    @Shadow @Final private String name;
    @Unique private boolean opsec$fromPacket;
    @Unique private boolean opsec$reported;
    @Unique private Object opsec$cachedBlocked;

    @Override
    public void opsec$setFromPacket() {
        this.opsec$fromPacket = true;
    }

    @WrapOperation(
            method = "getNestedComponent",
            at = @At(value = "INVOKE", target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"))
    private Object opsec$interceptKeybind(Supplier<?> supplier, Operation<Object> original) {
        if (!this.opsec$fromPacket) return original.call(supplier);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.hasSingleplayerServer()) return original.call(supplier);
        if (!OpSec.translationProtectionEnabled()) return original.call(supplier);
        if (opsec$cachedBlocked != null) return opsec$cachedBlocked;

        if (OpSecRegistry.isWhitelistedKeybind(name)) return original.call(supplier);

        if (OpSecKeybindDefaults.hasDefault(name)) {
            if (!OpSec.fakeDefaultKeybinds()) return original.call(supplier);
            String spoofed = OpSecKeybindDefaults.getDefault(name);
            Component replacement = Component.literal(spoofed != null ? spoofed : name);
            opsec$cachedBlocked = replacement;
            return replacement;
        }

        String packValue = OpSecRegistry.serverPackTranslation(name);
        Component replacement = Component.literal(packValue != null ? packValue : name);
        opsec$cachedBlocked = replacement;
        if (!opsec$reported) {
            opsec$reported = true;
            OpSecAlerts.alert("keybind-probe", "Blocked keybind probe from server: " + name);
        }
        return replacement;
    }
}
