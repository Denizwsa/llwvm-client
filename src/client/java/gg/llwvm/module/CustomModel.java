package gg.llwvm.module;

import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;

/** 1.21.11 Custom Model selector; applies child/adult proportions to the chosen model. */
public final class CustomModel extends Module {
    private static final String NONE = "None";
    private static final String[] MODELS = {
            "Keita", "Fumi-chan", "Inaho", "Kanchi", "Kuma", "Keita's Dad", "Keita's Mom",
            "Keizo", "Keinosuke", "O-Fumi", "Mac", "Dorothy", "Enma", "Jibanyan", "Whisper",
            "Komasan", "Komajiro", "Robonyan", "Fuyunyan", "Bushinyan", "Blizzaria",
            "Lord Enma", "Belle", "TungTung", "Sergeant Burly"
    };

    public static final Setting.Mode selfModel = new Setting.Mode("Self Model", NONE,
            prependNone());
    public static final Setting.Mode othersModel = new Setting.Mode("Others Model", NONE,
            prependNone());

    public CustomModel() {
        super("CustomModel", Category.RENDER, 0);
        keybind.visible = false;
        add(selfModel);
        add(othersModel);
    }

    private static String[] prependNone() {
        String[] all = new String[MODELS.length + 1];
        all[0] = NONE;
        System.arraycopy(MODELS, 0, all, 1, MODELS.length);
        return all;
    }

    public static boolean isActive() {
        Module m = gg.llwvm.core.ModuleManager.get("CustomModel");
        return m != null && m.isEnabled();
    }

    public static float scaleFor(String model) {
        if (model == null || model.equals(NONE)) return 1.0F;
        String lower = model.toLowerCase();
        return lower.contains("dad") || lower.contains("mom") || lower.contains("sergeant")
                ? 1.0F : 0.88F;
    }

    @Override protected void onEnable() {}
    @Override protected void onDisable() {}
}
