package wsa.llwvm.mixin.client;

import wsa.llwvm.util.LegacyPackPaths;
import wsa.llwvm.util.PackCompatLayer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.8 resource pack compatibility:
 * - every pack whose pack.mcmeta says pack_format <= 3 is wrapped so its old
 *   layout/names are served under modern ids (priority order preserved);
 * - a legacy id that nothing provides (a 1.8 model referencing
 *   {@code blocks/stone}) falls back to the modern id.
 */
@Mixin(MultiPackResourceManager.class)
public abstract class MultiPackResourceManagerMixin {
   @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, ordinal = 0)
   private static List<PackResources> wsamiaw$wrapLegacyPacks(List<PackResources> packs) {
      if (packs == null) {
         return null;
      }
      List<PackResources> out = new ArrayList<>(packs.size());
      for (PackResources pack : packs) {
         out.add(PackCompatLayer.wrap(pack));
      }
      return out;
   }

   @Inject(method = "getResource", at = @At("RETURN"), cancellable = true)
   private void wsamiaw$legacyToModern(Identifier id, CallbackInfoReturnable<Optional<Resource>> cir) {
      if (cir.getReturnValue() == null || cir.getReturnValue().isPresent()) {
         return;
      }
      Identifier modern = LegacyPackPaths.toModern(id);
      if (modern == null) {
         return;
      }
      Optional<Resource> found = ((MultiPackResourceManager)(Object)this).getResource(modern);
      if (found.isPresent()) {
         cir.setReturnValue(found);
      }
   }
}
