package wsa.llwvm.hacks.features.render;

import net.caffeinemc.mods.sodium.client.SodiumClientMod;
import net.caffeinemc.mods.sodium.client.gui.SodiumOptions;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;

public class Sodium extends Module {

    @Setting
    public static final BooleanValue entityCulling = new BooleanValue("Entity Culling", true);

    @Setting
    public static final BooleanValue fogOcclusion = new BooleanValue("Fog Occlusion", true);

    @Setting
    public static final BooleanValue blockFaceCulling = new BooleanValue("Block Face Culling", true);

    @Setting
    public static final BooleanValue onlyVisibleTextures = new BooleanValue("Only Visible Textures", true);

    @Setting
    public static final BooleanValue hiddenFluidCulling = new BooleanValue("Hidden Fluid Culling", true);

    private static boolean snapshotValid;
    private static boolean previousEntityCulling;
    private static boolean previousFogOcclusion;
    private static boolean previousBlockFaceCulling;
    private static boolean previousOnlyVisibleTextures;
    private static boolean previousHiddenFluidCulling;

    public Sodium() {
        super("Sodium", ModuleCategory.Render, Keys.KEY_UNKNOWN, true, true);
    }

    @Override
    public String description() {
        return "Controls bundled Sodium renderer performance options";
    }

    @Override
    public void onEnable() {
        SodiumOptions options = options();
        if (options == null) return;

        saveSnapshot(options);
        applyConfig(options);
    }

    @Override
    public void onDisable() {
        if (!snapshotValid) return;

        SodiumOptions options = options();
        if (options != null) restoreSnapshot(options);
        snapshotValid = false;
    }

    @Override
    public void onTick(TickEvent event) {
        SodiumOptions options = options();
        if (options == null) return;

        if (!snapshotValid) saveSnapshot(options);
        applyConfig(options);
    }

    private static void saveSnapshot(SodiumOptions options) {
        previousEntityCulling = options.performance.useEntityCulling;
        previousFogOcclusion = options.performance.useFogOcclusion;
        previousBlockFaceCulling = options.performance.useBlockFaceCulling;
        previousOnlyVisibleTextures = options.performance.animateOnlyVisibleTextures;
        previousHiddenFluidCulling = options.quality.hiddenFluidCulling;
        snapshotValid = true;
    }

    private static void restoreSnapshot(SodiumOptions options) {
        options.performance.useEntityCulling = previousEntityCulling;
        options.performance.useFogOcclusion = previousFogOcclusion;
        options.performance.useBlockFaceCulling = previousBlockFaceCulling;
        options.performance.animateOnlyVisibleTextures = previousOnlyVisibleTextures;
        options.quality.hiddenFluidCulling = previousHiddenFluidCulling;
    }

    private static void applyConfig(SodiumOptions options) {
        options.performance.useEntityCulling = entityCulling.get();
        options.performance.useFogOcclusion = fogOcclusion.get();
        options.performance.useBlockFaceCulling = blockFaceCulling.get();
        options.performance.animateOnlyVisibleTextures = onlyVisibleTextures.get();
        options.quality.hiddenFluidCulling = hiddenFluidCulling.get();
    }

    private static SodiumOptions options() {
        try {
            return SodiumClientMod.options();
        } catch (IllegalStateException | NoClassDefFoundError ignored) {
            return null;
        }
    }
}
