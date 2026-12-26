package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.input.Keys;

public class Capes extends Module {

    @Setting
    public static final BooleanValue customCape = new BooleanValue("Custom Cape", false);

    @Setting
    public static final BooleanValue capeOverride = new BooleanValue("Cape Override", true, customCape::get);

    @Setting
    public static final BooleanValue enchantmentGlint = new BooleanValue("Enchantment Glint", true);

    private static final ClientAsset.Texture CUSTOM_CAPE = new ClientAsset.ResourceTexture(
            Identifier.fromNamespaceAndPath("llwvm", "cape"),
            Identifier.fromNamespaceAndPath("llwvm", "cape.png")
    );

    public Capes() {
        super("Capes", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, false);
    }

    public static boolean isCustomCapeActive() {
        return ModuleManager.getModuleState(Capes.class) && customCape.get();
    }

    public static PlayerSkin applyCustomCape(PlayerSkin skin) {
        if (skin == null || !isCustomCapeActive() || skin.cape() != null && !capeOverride.get())
            return skin;

        return new PlayerSkin(skin.body(), CUSTOM_CAPE, CUSTOM_CAPE, skin.model(), skin.secure());
    }

    public static boolean isCapeEnabledLocally() {
        return mc.options.isModelPartEnabled(PlayerModelPart.CAPE);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

}
