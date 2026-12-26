package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.custommodel.CustomModelRenderer;
import wsa.llwvm.utils.render.custommodel.ModelCatalog;
import wsa.llwvm.utils.render.custommodel.ModelProfile;
import wsa.llwvm.utils.value.ListValue;

public final class CustomModel extends Module {
    private static final String NONE = "None";

    @Setting
    public static final ListValue selfModel = new ListValue("Self Model", options(), ModelCatalog.MODELS.get(0).label);

    @Setting
    public static final ListValue othersModel = new ListValue("Others Model", options(), NONE);

    public CustomModel() {
        super("Custom Model", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    private static String[] options() {
        String[] labels = ModelCatalog.labels();
        String[] options = new String[labels.length + 1];
        options[0] = NONE;
        System.arraycopy(labels, 0, options, 1, labels.length);
        return options;
    }

    public static ModelProfile profileFor(boolean self) {
        int index = (self ? selfModel : othersModel).getCurrentIndex() - 1;
        return index < 0 || index >= ModelCatalog.MODELS.size() ? null : ModelCatalog.MODELS.get(index);
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
        CustomModelRenderer.reset();
    }
}
