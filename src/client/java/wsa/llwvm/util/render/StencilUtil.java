package wsa.llwvm.util.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import org.lwjgl.opengl.GL11;

/**
 * Stencil helpers. The GL stencil state calls are still valid core-profile
 * state, but {@link #setup(RenderTarget)} can no longer graft a depth
 * renderbuffer onto the target: 1.21.11 render targets own their depth
 * attachment (allocated when {@code useDepth} is set), so setup is a no-op.
 */
public final class StencilUtil {
   public static void enable() {
      GL11.glEnable(GL11.GL_STENCIL_TEST);
   }

   public static void disable() {
      GL11.glDisable(GL11.GL_STENCIL_TEST);
   }

   public static void stencil(Runnable runnable) {
      GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
      GL11.glStencilFunc(GL11.GL_ALWAYS, 1, 0xFF);
      GL11.glStencilMask(0xFF);
      GL11.glDepthMask(false);
      GL11.glColorMask(false, false, false, false);
      GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
      runnable.run();
      GL11.glStencilFunc(GL11.GL_EQUAL, 1, 0xFF);
      GL11.glStencilMask(0);
      GL11.glDepthMask(true);
      GL11.glColorMask(true, true, true, true);
   }

   public static void setup(RenderTarget framebuffer) {
      // Depth attachment is managed by the RenderTarget itself on 1.21.11.
   }
}
