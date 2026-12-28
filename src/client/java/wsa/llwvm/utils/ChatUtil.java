package wsa.llwvm.utils;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public class ChatUtil implements IMinecraft {

    public static void showLog(String string) {
        LogUtils.getLogger().info(string);
    }

    public static void printChat(String string) {
        printModifiedChat(Component.literal("> " + string));
    }

    public static void printModifiedChat(MutableComponent mutableText) {
        printModifiedChat((Component) mutableText);
    }

    public static void printModifiedChat(Component component) {
        if (component == null || wsa.llwvm.hacks.features.player.OpSec.isActive())
            return;

        mc.execute(() -> mc.gui.hud.getChat().addClientSystemMessage(component));
    }
}
