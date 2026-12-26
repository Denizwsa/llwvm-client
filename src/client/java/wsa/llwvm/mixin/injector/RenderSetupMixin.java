package wsa.llwvm.mixin.injector;

import wsa.llwvm.hacks.features.render.LegacyRenderer;
import wsa.llwvm.utils.render.LegacyGlint;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RenderSetup.class)
public abstract class RenderSetupMixin {

    @WrapOperation(method = "prepareTextures", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;getTexture(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/TextureHandle;"))
    private TextureHandle legacyRendererGlintTextureHook(TextureManager instance, Identifier location, Operation<TextureHandle> original) {
        return original.call(instance, LegacyRenderer.isGlintActive() ? LegacyGlint.texture(location) : location);
    }
}
