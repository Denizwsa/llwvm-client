package gg.llwvm.mixin;

import gg.llwvm.gui.AltManagerScreen;
import gg.llwvm.mixin.accessor.ScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds an Alt Manager button at the top-left of the vanilla title screen. */
@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    @Inject(method = "init()V", at = @At("TAIL"))
    private void llwvm$addAltManagerButton(CallbackInfo ci) {
        ((ScreenAccessor) this).llwvm$addWidget(Button.builder(
                Component.literal("Alt Manager"),
                button -> Minecraft.getInstance().gui.setScreen(new AltManagerScreen()))
                .bounds(8, 8, 110, 20)
                .build());
    }
}
