package wsa.llwvm.hacks;

import wsa.llwvm.Client;
import wsa.llwvm.events.EventManager;
import wsa.llwvm.events.EventListener;
import wsa.llwvm.events.features.*;
import wsa.llwvm.hacks.features.combat.*;
import wsa.llwvm.hacks.features.dev.*;
import wsa.llwvm.hacks.features.exploit.*;
import wsa.llwvm.hacks.features.exploit.disabler.DisablerModule;
import wsa.llwvm.hacks.features.movement.*;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.hacks.features.movement.fly.features.WatchdogLegacyFly;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.hacks.features.nulling.PluginsDetector;
import wsa.llwvm.hacks.features.player.*;
import wsa.llwvm.hacks.features.render.*;
import wsa.llwvm.hacks.features.world.*;
import wsa.llwvm.hacks.features.world.Timer;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.GuiInputBlocker;
import wsa.llwvm.utils.entity.PlayerUtil;
import wsa.llwvm.utils.math.BehaviorUtils;
import wsa.llwvm.utils.packet.BlinkUtil;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.mixin.Initializer;
import wsa.llwvm.utils.math.Tuple;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import wsa.llwvm.utils.input.Keys;
import xyz.breadloaf.imguimc.config.WindowConfigManager;
import xyz.breadloaf.imguimc.customwindow.ModuleRenderable;
import xyz.breadloaf.imguimc.screen.EmptyScreen;

import java.lang.reflect.Field;
import java.util.*;

public class ModuleManager implements EventListener {
    private static final ModuleManager INSTANCE = new ModuleManager();

    public static final List<Module> modules = new ArrayList<>();
    public static final List<Module> devModules = new ArrayList<>();
    public static final List<Module> allModules = new ArrayList<>();
    public static boolean isDebugRendering = false;

    public static int rotTick = 0;

    public static int transactionCounter = 0;
    public static boolean gettingTransactions = false;

    public static boolean plChecked = false;
    private static boolean needPlReCheck = false;

    private static final Map<Class<?>, List<Field>> settingsCache = new HashMap<>();
    private static final Map<Class<?>, Module> moduleByClass = new HashMap<>();
    private static final Map<String, Module> moduleByName = new HashMap<>();
    private static EventManager registeredEventManager;

    public static synchronized void onInitialize() {
        unregisterExistingListeners();

        clearModuleRegistry();

        modules.addAll(List.of(
                new SpeedModule(), new FlyModule(), new ElytraFly(), new EntityControl(), new Performance(), new EntityCulling(), new KillAura(), new HitSelect(), new Backtrack(),
                new SpinBot(), new AntiBot(), new Criticals(), new Teams(), new Velocity(), new Phase(), new ServerCrasher(), new Spammer(),
                new InventoryMove(), new wsa.llwvm.hacks.features.movement.TargetStrafeModule(), new Jesus(), new NoSlow(), new LongJump(), new ChestStealer(), new FastLadder(), new InvManager(), new NoFall(),
                new Sprint(), new DiscordRPC(), new ThunderDetector(), new KillEffect(), new Trails(), new NoRender(), new Camera(), new Breaker(), new CivBreak(),
                new Timer(), new Nuker(), new NoteBot(), new Xray(), new CaveFinder(), new Scaffold(), new Blink(), new ExploitPatcher(),
                new FullBright(), new DisablerModule(), new OldHitting(), new ItemPhysics(), new Freecam(), new Capes(), new MurdererDetector(), new PathFinder(),
                new FastBreak(), new EntityDesync(), new Step(), new AntiVoid(), new AutoFish(), new AlwaysRiptide(), new WorldTime(),
                new ChatCommands(), new ServerRotations(), new PluginsDetector(), new NameTags(), new MovementFix(),
                new AntiCheatDetector(), new HackerDetector(), new WidelyPutin(), new Imposter(), new CustomModel(), new Stalker(),
                new PacketDuper(), new SneakSpam(), new ClickGui(), new ConsoleSpammer(), new Reach(), new NoCombatDelay(), new TPSSync(),
                new AutoBypass(), new PingDisabler(), new QuickMacro(), new WTap(), new PianoProGamer(), new SafeWalk(), new AutoWalk(),
                new MiddleClick(), new SpeedEffectFix(), new NoBlockEffects(), new FastFall(), new Spider(), new VisualSpoofer(), new PacketMine(),
                new TrueSight(), new Chams(), new AutoTool(), new HUDHider(), new LegacyRenderer(), new RewoundHider(), new FastUse(), new WeaponExploit(),
                new AutoHeal(), new AutoTotem(), new AntiEffects(), new FastPlace(), new Automation(), new ClientSpoofer(), new Portal(), new Teleportation(), new NoLoadingDelay(), new ReportAbuse(), new WorldMap(),
                new Esp(), new OpSec(), new DynamicIsland(), new TargetEsp(), new HitEffect(), new JumpCircle(),
                new TotemPop(), new SpawnerRadar(), new ServerAlerts(), new StashFinder(), new Tracers(), new Arrows(),
                new WorldCubes(), new Spirits(), new CriticalHitEffect(), new JumpEffect(), new DashTrail(), new FrostTrail(),
                new TNTTimer(), new PotionBurst(), new LogoutSpots()
        ));

        devModules.addAll(List.of(
                new SigmaBitcoinMiner(), new TargetUUIDDebugger(), new NoMoreAutism(), new ChatExceptionChecker(),
                new BlueMapPlayerTracker(), new MovementDebugger(), new MMCFly(), new GrimFly(), new GrimSpeedModule(), new TrySex(),
                new VeinMiner(), new TunnelMiner(), new GhostHand(),
                new LengBreaker(), new Harvester(), new AutoMine(), new AutoToolSaver(), new CityBreaker(), new BreakESP(),
                new AutoWeapon(), new AutoGapple(), new AutoShield(), new TriggerBot(), new AimAssist(),
                new BowAimbot(), new AntiFireball(), new PopCounter(), new AutoXP(), new CrystalAura(), new TextDebugger(), new DevFeatures()
        ));

        allModules.addAll(modules);
        allModules.addAll(devModules);

        sortModules(modules);
        sortModules(devModules);
        sortModules(allModules);

        for (Module module : allModules) {
            moduleByClass.put(module.getClass(), module);
            moduleByName.put(module.moduleName, module);
        }

        registeredEventManager = Client.eventManager;
        registeredEventManager.register(INSTANCE);

        activateInitialModuleStates();

        for (Module module : allModules) {
            if (module.isLocked()) {
                module.enforceLock();
                registeredEventManager.register(module);
            }
        }
    }

    public static synchronized void shutdown() {
        unregisterExistingListeners();
    }

    private static void clearModuleRegistry() {
        modules.clear();
        devModules.clear();
        allModules.clear();
        moduleByClass.clear();
        moduleByName.clear();
        settingsCache.clear();
    }

    private static void sortModules(List<Module> moduleList) {
        moduleList.sort(Comparator.comparing(module -> module.moduleName));
    }

    private static void unregisterExistingListeners() {
        if (registeredEventManager != null) {
            registeredEventManager.unregister(INSTANCE);
            for (Module module : allModules)
                registeredEventManager.unregister(module);
        }
        for (Module module : allModules) {
            try {
                module.dispose(registeredEventManager);
            } catch (RuntimeException | Error failure) {
                System.err.println("Failed to dispose module: " + module.moduleName);
                failure.printStackTrace(System.err);
            }
        }
        registeredEventManager = null;
    }

    private static void activateInitialModuleStates() {
        for (Module module : allModules) {
            try {
                module.activateInitialState();
            } catch (RuntimeException | Error failure) {
                System.err.println("Failed to activate module: " + module.moduleName);
                failure.printStackTrace(System.err);
            }
        }

        Interface.reloadSortedModules();
    }

    public static List<Field> getSettings(Object module) {
        if (module == null) return Collections.emptyList();
        return settingsCache.computeIfAbsent(module.getClass(), ModuleManager::collectSettings);
    }

    private static List<Field> collectSettings(Class<?> moduleClass) {
        List<Field> settings = new ArrayList<>();
        for (Field field : moduleClass.getDeclaredFields()) {
            if (!field.isAnnotationPresent(Module.Setting.class)) continue;

            field.setAccessible(true);
            settings.add(field);
        }
        return List.copyOf(settings);
    }

    public static boolean getModuleState(Class<? extends Module> moduleClass) {
        Module m = moduleByClass.get(moduleClass);
        return m != null && m.isFunctional();
    }

    public static <T extends Module> T getModule(Class<T> moduleClass) {
        Module m = moduleByClass.get(moduleClass);
        return m == null ? null : moduleClass.cast(m);
    }

    public static Module getModuleByName(String moduleName) {
        return moduleName == null ? null : moduleByName.get(moduleName);
    }

    public static void pullDebugScreen() {
        WindowConfigManager.saveAll();
        Initializer.pullEveryRenderable();
        if (mc.gui.screen() instanceof EmptyScreen) {
            GuiInputBlocker.setClosingDebugScreen(true);
            try {
                mc.gui.setScreen(null);
            } finally {
                GuiInputBlocker.setClosingDebugScreen(false);
            }
        }
        isDebugRendering = false;
        transactionCounter = 0;
        gettingTransactions = false;
    }

    @Override
    public void onWorld(WorldEvent event) {
        resetWorldState(event.previousWorld != null);
    }

    @Override
    public void onWorldLeave(WorldLeaveEvent event) {
        resetWorldState(true);
    }

    private void resetWorldState(boolean saveConfig) {
        for (Module module : modules) {
            if (module.tempEnabled && (module instanceof PluginsDetector || module instanceof Blink))
                module.toggle();
            else if (module.tempEnabled && (module instanceof InvManager || module instanceof ChestStealer || module instanceof Scaffold || module instanceof KillAura || module instanceof FlyModule || module instanceof SpeedModule)) {
                module.toggle();
                Client.notificationManager.addNotification("World Change", "Automatically disabled " + module.moduleName);
            }
        }

        if (!ModuleManager.getModuleState(Breaker.class) && Breaker.resetAutoWhitelist(true))
            Client.notificationManager.addNotification("Auto Whitelist", "Reset bed whitelist");

        if (Client.loaded && saveConfig)
            Client.configManager.saveCurrentIfFilesExist();

        BehaviorUtils.noKillAura = false;

        PlayerUtil.INSTANCE.fullResetSpoofState();

        if (Client.nanoVgManager != null)
            Client.nanoVgManager.discardQueuedRenderers();

        plChecked = false;
        PluginsDetector.plugins = null;
        PluginsDetector.detectedAcs = null;
        needPlReCheck = true;
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
        if (mc.player == null || mc.level == null) return;

        Packet<?> packet = event.packet;

        WatchdogLegacyFly.trackPearl(packet);

        if (gettingTransactions && packet instanceof ServerboundPongPacket) {
            transactionCounter += 1;
            ChatUtil.printChat(((ServerboundPongPacket) packet).getId() + " (x" + transactionCounter + ")");
            ModuleRenderable.addCommandLog(((ServerboundPongPacket) packet).getId() + " (x" + transactionCounter + ")");
            if (transactionCounter >= 10) {
                ChatUtil.printChat("Logged 10x transactions!");
                ModuleRenderable.addCommandLog("Logged 10x transactions!");
                transactionCounter = 0;
                gettingTransactions = false;
            }
        }

        if (BlinkUtil.INSTANCE.getBlinking() && Blink.shouldBlinkOutgoing() && !BlinkUtil.INSTANCE.getLimiter() && !getModuleState(Freecam.class)) {
            if (KillAura.isSendingSpreadTeleportPacket()
                    || Teleportation.isSendingSpreadTeleportPacket())
                return;

            if (packet instanceof ServerboundMovePlayerPacket
                    && (KillAura.shouldSuppressMovementDuringSpreadTeleport()
                    || Teleportation.shouldSuppressMovement())) {
                event.cancel();
                return;
            }

            if (packet instanceof ServerboundMovePlayerPacket || ModuleManager.getModuleState(KillAura.class) && KillAura.closestEntity != null && KillAura.shouldCancelUseItemOnWhileBlinking() && packet instanceof ServerboundUseItemOnPacket)
                event.cancel();

            if (packet instanceof ServerboundMovePlayerPacket.Pos || packet instanceof ServerboundMovePlayerPacket.Rot || packet instanceof ServerboundMovePlayerPacket.PosRot || packet instanceof ServerboundMovePlayerPacket.StatusOnly || packet instanceof ServerboundPlayerCommandPacket || packet instanceof ServerboundUseItemOnPacket || packet instanceof ServerboundPlayerActionPacket || packet instanceof ServerboundUseItemPacket || Blink.shouldBlinkTransactions() && packet instanceof ServerboundPongPacket) {
                event.cancel();
                BlinkUtil.INSTANCE.addPacket(packet);
            }
        }
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (mc.player == null || mc.level == null) return;

        if (BlinkUtil.INSTANCE.getBlinking() && Blink.shouldQueueIncoming(event.packet) && !getModuleState(Freecam.class)) {
            event.cancel();
            BlinkUtil.INSTANCE.addIncomingPacket(event.packet);
        }
    }

    @Override
    public void onKey(KeyboardEvent event) {
        boolean shouldOpenEmptyScreen = false;

        if (GuiInputBlocker.shouldBlockMinecraftKeyEvent(event.key))
            return;

        int openKey = ClickGui.getOpenGuiKey();
        // 229 = SDL scancode for Right Shift (26.4), 344 = legacy GLFW code.
        boolean isRightShift = event.key == 229 || event.key == Keys.KEY_RIGHT_SHIFT;
        boolean boundIsRightShift = openKey == 229 || openKey == Keys.KEY_RIGHT_SHIFT;
        boolean guiKeyPressed = (event.key == openKey || (isRightShift && boundIsRightShift))
                && event.action == Keys.PRESS;
        if (guiKeyPressed) {
            if (isDebugRendering) {
                pullDebugScreen();
            } else {
                GuiInputBlocker.releaseMovementKeys();
                mc.mouseHandler.releaseMouse();
                gg.llwvm.LlwvmClient.toggleGui();
            }
            return;
        } else if (event.key == Keys.KEY_ESCAPE && event.action == Keys.PRESS) {
            if (mc.gui.screen() instanceof gg.llwvm.gui.ClickGui) {
                // ClickGui closes itself on the next tick (deferred), so vanilla
                // does not also open the pause menu for this ESC press.
                return;
            }
            if (!isDebugRendering)
                return;
            if (!(mc.gui.screen() instanceof EmptyScreen))
                pullDebugScreen();
        }

        if (mc.gui.screen() == null) {
            for (Module m : allModules) {
                if (!m.isLocked() && event.key == m.key && event.action == Keys.PRESS)
                    m.toggleByUser();
            }
        }

        if (shouldOpenEmptyScreen && mc.gui.screen() == null)
            mc.gui.setScreen(new EmptyScreen());
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.level == null) return;

        Queue<Tuple<Integer, Integer>> pending = RenderUtil.getPending();
        if (!pending.isEmpty()) {
            int perTick = 4;

            int count = Math.min(perTick, pending.size());
            for (int i = 0; i < count; i++) {
                Tuple<Integer, Integer> pos = pending.poll();
                if (pos == null) break;

                int cx = pos.getFirst();
                int cz = pos.getSecond();
                mc.level.setSectionRangeDirty(cx >> 4, -64 >> 4, cz >> 4, (cx + 15) >> 4, mc.level.getHeight() >> 4, (cz + 15) >> 4);
            }
        }
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null) return;

        Client.rotationManager.update();
        Client.rotationManager.aimHistory.tick(!getModuleState(KillAura.class) || !KillAura.usesUndetectableRotating());

        if (needPlReCheck && mc.player.tickCount >= 50) {
            for (Module module : modules) {
                if (!module.tempEnabled && module instanceof PluginsDetector) {
                    module.toggle();
                    break;
                }
            }

            needPlReCheck = false;
            if (getModuleState(AntiCheatDetector.class))
                AntiCheatDetector.shouldNotify = true;
        }
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (mc.player == null) return;

        if (isDebugRendering && mc.gui.screen() == null)
            mc.gui.setScreen(new EmptyScreen());

        if (Client.rotationManager.isRotating()) {
            event.yaw = Client.rotationManager.getRotationYaw();
            event.pitch = Client.rotationManager.getRotationPitch();
            rotTick++;
        } else if (rotTick != 0) rotTick = 0;
    }
}
