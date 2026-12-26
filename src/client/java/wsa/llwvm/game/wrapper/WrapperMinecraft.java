package wsa.llwvm.game.wrapper;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.io.File;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.User;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * gg-internal wrapper over {@link Minecraft}. Method names are kept stable from the 1.8.9
 * client; return/parameter types are the 1.21.11 equivalents (see port report).
 */
public final class WrapperMinecraft {
   private static final MethodHandle SESSION_SETTER;
   private static final MethodHandle RIGHT_CLICK_DELAY_GETTER;
   private static final MethodHandle RIGHT_CLICK_DELAY_SETTER;
   private static final MethodHandle MISS_TIME_GETTER;
   private static final MethodHandle MISS_TIME_SETTER;
   private static final MethodHandle START_ATTACK_METHOD;
   private static final MethodHandle START_USE_ITEM_METHOD;
   private final Minecraft instance;

   public WrapperMinecraft(Minecraft instance) {
      this.instance = instance;
   }

   /** Binds a vanilla texture (by identifier) on the default texture unit, for raw-GL gg shaders. */
/**
    * Raw GL texture id of a registered texture, or -1 when unavailable.
    *
    * <p>26.4 hides the GL backend texture class, so the id is read
    * reflectively. This is a GL-backend-only bridge for the remaining legacy
    * raw-GL shaders; on the Vulkan backend it returns -1.
    */
/**
    * Raw GL id of a Blaze3D texture, or -1. 26.4 hides the GL backend texture
    * class, so the id is read reflectively; on the Vulkan backend it is -1.
    */
/** GL texture id of a render target's colour attachment (for raw-GL gg passes), or -1. */
/**
    * Binds a scratch FBO with the target's colour (and depth, if any) attached and the
    * viewport set to the target size. This replaces the 1.8.9
    * {@code Framebuffer.bindFramebuffer(boolean)} on the main target: in 1.21.11 the main
    * target is a {@link RenderTarget} whose FBO is owned by the command encoder, so raw-GL
    * gg passes attach its colour texture to their own FBO instead.
    */
private static int resolveTex;

   /**
    * Resolves a render target's colour into an owned single-sample texture
    * (blit via the scratch FBO) for raw-GL passes that sample the scene with
    * a plain sampler2D. Sampling a multisample target texture directly
    * reads black, so fullscreen passes must go through here. Returns -1
    * when the blit is unavailable (callers skip their pass).
    */
/** Returns (creating if needed) a scratch FBO with the target's attachments bound to it. */
public DeltaTracker timer() {
      return this.instance.getDeltaTracker();
   }

   public WrapperPlayerControllerMP playerController() {
      if (this.instance.gameMode == null) return null;
      return new WrapperPlayerControllerMP(this.instance.gameMode);
   }

   public void shutdown() {
      this.instance.stop();
   }

   public @Nullable LocalPlayer player() {
      return this.instance.player;
   }

   public User session() {
      return this.instance.getUser();
   }

   public ScaledResolution createScaledResolution() {
      return new ScaledResolution(this.instance);
   }

   public void clickMouse() {
      try {
         START_ATTACK_METHOD.invoke((Minecraft)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public void rightClickMouse() {
      try {
         START_USE_ITEM_METHOD.invoke((Minecraft)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public boolean isSingleplayer() {
      return !this.instance.isMultiplayerServer();
   }

   public @Nullable ServerData currentServerData() {
      return this.instance.getCurrentServer();
   }

   public CompletableFuture<Void> addScheduledTask(Runnable runnable) {
      return this.instance.submit(runnable);
   }

   public void displayGuiScreen(@Nullable Screen screen) {
      this.instance.setScreenAndShow(screen);
   }

   public LevelRenderer renderGlobal() {
      return this.instance.levelRenderer;
   }

   public SoundManager soundHandler() {
      return this.instance.getSoundManager();
   }

   public void rightClickDelayTimer(int v) {
      try {
         RIGHT_CLICK_DELAY_SETTER.invoke((Minecraft)this.instance, v);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public int rightClickDelayTimer() {
      try {
         return (int)RIGHT_CLICK_DELAY_GETTER.invoke((Minecraft)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public void leftClickCounter(int v) {
      try {
         MISS_TIME_SETTER.invoke((Minecraft)this.instance, v);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public int leftClickCounter() {
      try {
         return (int)MISS_TIME_GETTER.invoke((Minecraft)this.instance);
      } catch (Throwable e) {
         throw new RuntimeException(e);
      }
   }

   public @Nullable ClientLevel world() {
      return this.instance.level;
   }

   public @Nullable ClientPacketListener netHandler() {
      return this.instance.getConnection();
   }

   public @Nullable Entity renderViewEntity() {
      return this.instance.getCameraEntity();
   }

   public EntityRenderDispatcher renderManager() {
      return this.instance.getEntityRenderDispatcher();
   }

   public Font fontRenderer() {
      return this.instance.font;
   }

   public RenderTarget framebuffer() {
      return this.instance.gameRenderer.mainRenderTarget();
   }

   public @Nullable HitResult objectMouseOver() {
      return this.instance.hitResult;
   }

   public GameRenderer entityRenderer() {
      return this.instance.gameRenderer;
   }

   public @Nullable Screen currentScreen() {
      return this.instance.gui.screen();
   }

   public int displayHeight() {
      return this.instance.getWindow().getHeight();
   }

   public int displayWidth() {
      return this.instance.getWindow().getWidth();
   }

   public Options gameSettings() {
      return this.instance.options;
   }

   public File mcDataDir() {
      return this.instance.gameDirectory;
   }

   public Gui inGameGUI() {
      return this.instance.gui;
   }

   public TextureManager textureManager() {
      return this.instance.getTextureManager();
   }

   public ResourceManager resourceManager() {
      return this.instance.getResourceManager();
   }

   public boolean inGameHasFocus() {
      return this.instance.isWindowActive();
   }

   public void setSession(User user) {
      try {
         SESSION_SETTER.invoke((Minecraft)this.instance, user);
      } catch (Throwable throwable) {
         throw new RuntimeException(throwable);
      }
   }

   static {
      Lookup lookup = MethodHandles.lookup();
      try {
         Field session = wsa.llwvm.util.MappingReflect.field(Minecraft.class, "user", "field_1726");
         Field rightClickDelay = wsa.llwvm.util.MappingReflect.field(Minecraft.class, "rightClickDelay", "field_1752");
         Field missTime = wsa.llwvm.util.MappingReflect.field(Minecraft.class, "missTime", "field_1771");
         Method startAttack = wsa.llwvm.util.MappingReflect.method(Minecraft.class, "startAttack", "method_1536");
         Method startUseItem = wsa.llwvm.util.MappingReflect.method(Minecraft.class, "startUseItem", "method_1583");
         session.setAccessible(true);
         rightClickDelay.setAccessible(true);
         missTime.setAccessible(true);
         startAttack.setAccessible(true);
         startUseItem.setAccessible(true);
         SESSION_SETTER = lookup.unreflectSetter(session);
         RIGHT_CLICK_DELAY_GETTER = lookup.unreflectGetter(rightClickDelay);
         RIGHT_CLICK_DELAY_SETTER = lookup.unreflectSetter(rightClickDelay);
         MISS_TIME_GETTER = lookup.unreflectGetter(missTime);
         MISS_TIME_SETTER = lookup.unreflectSetter(missTime);
         START_ATTACK_METHOD = lookup.unreflect(startAttack);
         START_USE_ITEM_METHOD = lookup.unreflect(startUseItem);
      } catch (Throwable throwable) {
         throw new RuntimeException(throwable);
      }
   }
}
