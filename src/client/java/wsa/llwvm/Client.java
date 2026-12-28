package wsa.llwvm;

import wsa.llwvm.utils.IMinecraft;
import wsa.llwvm.configs.ConfigManager;
import wsa.llwvm.events.EventManager;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.screen.CustomTitleScreen;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.network.FileUtil;
import wsa.llwvm.utils.network.Yomi;
import wsa.llwvm.utils.render.custommodel.ModelDownloader;
import wsa.llwvm.utils.network.WebAccessUtil;
import wsa.llwvm.utils.NotificationManager;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.GraphicsApiCompatibility;
import wsa.llwvm.utils.render.OpenGlHudLayer;
import wsa.llwvm.utils.render.MainTargetFramebuffer;
import wsa.llwvm.utils.rotation.RotationManager;
import com.mojang.logging.LogUtils;
import org.nvgu.NVGU;
import org.slf4j.Logger;
import xyz.breadloaf.imguimc.config.WindowConfigManager;
import xyz.breadloaf.imguimc.imgui.ImguiLoader;

import java.util.concurrent.atomic.AtomicBoolean;

public class Client implements IMinecraft {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static String clientVersion = "7";

    public static volatile EventManager eventManager = null;
    public static ConfigManager configManager = null;
    public static RotationManager rotationManager = null;
    public static NanoVGManager nanoVgManager = null;
    public static NotificationManager notificationManager = null;
    public static volatile boolean loaded = false;
    public static String configLocation = "Wsa-cfg";
    private static final AtomicBoolean shutdown = new AtomicBoolean();

    public static void mixinInitializeHook() {
        WindowConfigManager.loadAll();
    }

    private static void migrateOldConfigFolder() {
        // Keep existing settings when the folder was renamed Krs-cfg -> Wsa-cfg.
        try {
            java.io.File old = new java.io.File("Krs-cfg");
            java.io.File current = new java.io.File(configLocation);
            if (old.isDirectory() && !current.exists()) {
                java.nio.file.Files.move(old.toPath(), current.toPath());
            }
        } catch (Exception ignored) {
        }
    }

    public static void inject() {
        migrateOldConfigFolder();
        ChatUtil.showLog("Started loading Wsa...");

        eventManager = new EventManager();
        ChatUtil.showLog("Initialized Event Manager");

        configManager = new ConfigManager();
        ChatUtil.showLog("Initialized Config Manager");

        rotationManager = new RotationManager();
        ChatUtil.showLog("Initialized Rotation Manager");

        nanoVgManager = new NanoVGManager();
        ChatUtil.showLog("Initialized NanoVG Manager");

        notificationManager = new NotificationManager();
        ChatUtil.showLog("Initialized Notification Manager");

        FileUtil.INSTANCE.doCfgNetLoaderAsync();
        ModelDownloader.startAsync();

        ModuleManager.onInitialize();
        ChatUtil.showLog("Initialized Module Manager");

        gg.llwvm.core.CrashGuard.beforeLoad();
        configManager.load();
        ChatUtil.showLog("Loaded config");

        FileUtil.INSTANCE.updateCheckAsync();
        Yomi.start();

        try {
            gg.llwvm.feature.tools.Systems.start();
        } catch (Throwable ignored) {
        }

        ChatUtil.showLog("Loaded Wsa Client " + clientVersion);
        loaded = true;
    }

    public static void shutdown() {
        if (!shutdown.compareAndSet(false, true))
            return;

        loaded = false;
        shutdownStep("main menu audio", CustomTitleScreen::stopMainMenuMusic);
        shutdownStep("modules", ModuleManager::shutdown);
        shutdownStep("configuration network executor", FileUtil.INSTANCE::shutdown);
        shutdownStep("web executor", WebAccessUtil::shutdown);
        shutdownStep("yomi connection", Yomi::shutdown);
        shutdownStep("notifications", () -> {
            if (notificationManager != null)
                notificationManager.clear();
        });
        shutdownStep("NanoVG render queue", () -> {
            if (nanoVgManager != null)
                nanoVgManager.shutdown();
        });
        shutdownStep("cached HUD layer", () -> {
            if (!GraphicsApiCompatibility.usesCompatibilityRenderer())
                OpenGlHudLayer.destroy();
                MainTargetFramebuffer.destroyLayers();
        });
        shutdownStep("ImGui", ImguiLoader::shutdown);
        shutdownStep("NanoVG", () -> GraphicsApiCompatibility.runWithOpenGlContext(() -> {
            if (NVGU.INSTANCE != null)
                NVGU.INSTANCE.destroy();
        }));
        shutdownStep("graphics API compatibility renderer", GraphicsApiCompatibility::shutdown);
    }

    private static void shutdownStep(String resource, Runnable shutdownAction) {
        try {
            shutdownAction.run();
        } catch (Throwable throwable) {
            LOGGER.warn("Failed to shut down {} resources", resource, throwable);
        }
    }

    public static void copyToClipboard(String string) {
        if (string == null) return;

        mc.keyboardHandler.setClipboard(string);
    }
}
