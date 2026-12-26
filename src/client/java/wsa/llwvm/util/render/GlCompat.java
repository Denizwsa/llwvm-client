package wsa.llwvm.util.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.backend.opengl.GlStateManager;

/**
 * Bridge to the GL backend's state manager for the remaining legacy raw-GL
 * shaders. 26.4 turned {@link GlStateManager}'s methods into instance methods
 * on the backend device, so static calls no longer compile.
 *
 * <p>GL-backend only: on the Vulkan backend the cast fails, which is exactly
 * why the legacy shader stack still has to be migrated to RenderPearl.
 */
public final class GlCompat {
   public static GlStateManager state() {
      try {
         Object device = RenderSystem.getDevice();
         return (GlStateManager)device.getClass().getMethod("stateManager").invoke(device);
      } catch (Throwable t) {
         throw new IllegalStateException("GL state manager unavailable (non-GL backend)", t);
      }
   }

   /** GL framebuffer object for a color/depth texture pair, or -1. */
   public static int fboOf(Object colorTexture, Object depthTexture) {
      if (colorTexture == null) {
         return -1;
      }
      try {
         Object device = RenderSystem.getDevice();
         Object dsa = device.getClass().getMethod("directStateAccess").invoke(device);
         for (java.lang.reflect.Method method : colorTexture.getClass().getMethods()) {
            if ("getFbo".equals(method.getName()) && method.getParameterCount() == 2) {
               method.setAccessible(true);
               return (Integer)method.invoke(colorTexture, dsa, depthTexture);
            }
         }
      } catch (Throwable ignored) {
      }

      return -1;
   }

   /** Raw GL id of a backend texture, or -1 (the GL texture class is not public in 26.4). */
   public static int glId(Object gpuTexture) {
      if (gpuTexture == null) {
         return -1;
      }
      try {
         java.lang.reflect.Method glId = gpuTexture.getClass().getMethod("glId");
         glId.setAccessible(true);
         return (Integer)glId.invoke(gpuTexture);
      } catch (Throwable ignored) {
         return -1;
      }
   }

   private GlCompat() {
   }
}
