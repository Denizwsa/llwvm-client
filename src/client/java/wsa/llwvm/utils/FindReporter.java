package wsa.llwvm.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Locale;

/**
 * Shared reporting helper for the DonutSMP-oriented finder modules.
 */
public final class FindReporter {
    private FindReporter() {
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    public static boolean onDonut() {
        Minecraft mc = mc();
        if (mc == null || mc.getConnection() == null)
            return false;
        ServerData data = mc.getConnection().getServerData();
        if (data == null || data.ip == null)
            return false;
        String address = data.ip.split(":", 2)[0].toLowerCase(Locale.ROOT);
        if (address.endsWith("."))
            address = address.substring(0, address.length() - 1);
        return address.equals("donutsmp.net") || address.endsWith(".donutsmp.net");
    }

    public static String serverAddress() {
        Minecraft mc = mc();
        if (mc == null || mc.getConnection() == null)
            return "";
        ServerData data = mc.getConnection().getServerData();
        return data == null || data.ip == null ? "" : data.ip;
    }

    public static String coordinates(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    public static void announce(String title, String text, boolean notify) {
        ChatUtil.printChat("[" + title + "] " + text);
        if (notify && wsa.llwvm.Client.notificationManager != null)
            wsa.llwvm.Client.notificationManager.addNotification(title, text);
    }

    public static void log(String fileName, String text) {
        Minecraft mc = mc();
        if (mc == null || mc.level == null || mc.gameDirectory == null)
            return;
        File directory = new File(mc.gameDirectory, "llwvm/findings");
        if (!directory.exists() && !directory.mkdirs())
            return;
        String world = mc.level.dimension().identifier().toString();
        String line = OffsetDateTime.now() + " [" + serverAddress() + "] [" + world + "] " + text;
        try (FileWriter writer = new FileWriter(new File(directory, fileName), true)) {
            writer.write(line);
            writer.write(System.lineSeparator());
        } catch (IOException ignored) {
        }
    }
}
