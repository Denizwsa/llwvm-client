package wsa.llwvm.util;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Opens bundled client resources via the ResourceManager.
 */
public final class ResourceFallback {
   private ResourceFallback() {
   }

   public static InputStream open(Identifier id) throws IOException {
      java.util.Optional<Resource> opt = Minecraft.getInstance().getResourceManager().getResource(id);
      if (opt.isPresent()) {
         return opt.get().open();
      }
      throw new FileNotFoundException(id.toString());
   }

}
