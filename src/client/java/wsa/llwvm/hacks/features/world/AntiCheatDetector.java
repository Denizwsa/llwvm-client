package wsa.llwvm.hacks.features.world;



import wsa.llwvm.Client;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.nulling.PluginsDetector;
import wsa.llwvm.utils.input.Keys;

import java.util.List;

public class AntiCheatDetector extends Module {

    public AntiCheatDetector() {
        super("Anti Cheat Detector", ModuleCategory.World, Keys.KEY_UNKNOWN, false, false);
    }

    public static boolean shouldNotify = false;

    private static String getAcStrings() {
        List<String> antiCheats = PluginsDetector.getAntiCheats();

        if (antiCheats == null) {
            if (!ModuleManager.plChecked)
                return "Checking...";
            else if (PluginsDetector.plugins == null || PluginsDetector.plugins.length == 0)
                return "No plugins found";
            else if (PluginsDetector.detectedAcs == null)
                return "No acs found";
        } else if (!antiCheats.isEmpty()) {
            return String.join(", ", antiCheats);
        }

        return "";
    }

    @Override
    public void onDisable() {
        shouldNotify = false;
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onWorld(WorldEvent event) {
        shouldNotify = false;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (mc.player == null || mc.level == null) {
            shouldNotify = false;
            return;
        }

        if (shouldNotify && ModuleManager.plChecked) {
            Client.notificationManager.addNotification("Anti Cheat Detector", getAcStrings());
            shouldNotify = false;
        }
    }
}
