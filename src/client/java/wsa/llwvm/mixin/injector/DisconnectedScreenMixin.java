package wsa.llwvm.mixin.injector;

import wsa.llwvm.Client;
import wsa.llwvm.utils.ConnectionDetailsPanel;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen {

    @Shadow
    @Final
    private DisconnectionDetails details;

    protected DisconnectedScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void llwvm$armReconnect(CallbackInfo ci) {
        gg.llwvm.feature.tools.AutoReconnect.onDisconnected();
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE
                && gg.llwvm.feature.tools.AutoReconnect.isPending()) {
            gg.llwvm.feature.tools.AutoReconnect.cancel();
            gg.llwvm.core.NotificationLog.add("Auto Reconnect", "Cancelled", false);
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        super.extractRenderState(context);

        boolean hideAddress = minecraft != null && minecraft.options != null && minecraft.options.hideServerAddress;
        Component reason = details == null ? null : details.reason();
        if (Client.nanoVgManager != null) {
            if (ConnectionDetailsPanel.hasSnapshot()) {
                Client.nanoVgManager.load(vg -> ConnectionDetailsPanel.renderDisconnected(vg, hideAddress, reason));
            }
            if (gg.llwvm.feature.tools.AutoReconnect.isPending()) {
                Client.nanoVgManager.load(gg.llwvm.feature.tools.AutoReconnect::renderOverlay);
            }
        }
    }
}
