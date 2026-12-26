package wsa.llwvm.mixin.injector;

import wsa.llwvm.hacks.features.world.NoLoadingDelay;
import wsa.llwvm.utils.render.LoadingSnapshot;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void krs$syncLoadingSnapshot(DeltaTracker deltaTracker, boolean shouldRenderLevel, boolean resourcesLoaded, CallbackInfo ci) {
        LoadingSnapshot.sync();
        Gui gui = (Gui) (Object) this;
        LoadingSnapshot.updateCursor(LoadingSnapshot.isShowing()
                && (gui.screen() instanceof ServerReconfigScreen || gui.overlay() instanceof LoadingOverlay && gui.screen() == null));
    }

    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Overlay;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
    )
    private void krs$hideLoadingOverlay(Overlay overlay, GuiGraphicsExtractor graphics, Operation<Void> original) {
        if (NoLoadingDelay.isActive() && overlay instanceof LoadingOverlay) {
            if (Minecraft.getInstance().level != null)
                return;
            if (LoadingSnapshot.isShowing()) {
                LoadingSnapshot.draw(graphics);
                return;
            }
        }
        original.call(overlay, graphics);
    }

    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
    )
    private void krs$hideReconfigScreen(Screen screen, GuiGraphicsExtractor graphics, Operation<Void> original) {
        if (screen instanceof ServerReconfigScreen && LoadingSnapshot.isShowing()) {
            LoadingSnapshot.draw(graphics);
            return;
        }
        original.call(screen, graphics);
    }

}
