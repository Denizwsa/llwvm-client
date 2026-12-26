package wsa.llwvm.mixin.injector;

import wsa.llwvm.screen.AltManager;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the vanilla title screen and adds a single "Alt Manager" button top-left. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {

    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void wsa$addAltManagerButton(CallbackInfo ci) {
        Screen self = (Screen) (Object) this;
        this.addRenderableWidget(Button.builder(Component.literal("Alt Manager"),
                      button -> this.minecraft.gui.setScreen(new AltManager(self)))
            .pos(10, 10)
            .size(118, 20)
            .build());
    }
}
