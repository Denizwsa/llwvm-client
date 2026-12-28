package wsa.llwvm.utils;

import wsa.llwvm.hacks.features.render.Interface;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.render.WsaTheme;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;

import java.awt.*;
import java.util.ArrayList;

public class NotificationManager {
    private static final int MAX_NOTIFICATIONS = 32;
    private static final int MAX_TITLE_LENGTH = 128;
    private static final int MAX_MESSAGE_LENGTH = 512;
    private static final Object NOTIFICATION_LOCK = new Object();
    private static final ArrayList<Notification> notifications = new ArrayList<>(MAX_NOTIFICATIONS);
    private final ArrayList<NotificationRenderEntry> renderEntries = new ArrayList<>(MAX_NOTIFICATIONS);
    private final ArrayList<NotificationRenderEntry> renderEntryPool = new ArrayList<>(MAX_NOTIFICATIONS);
    private static final float FIRST_BOTTOM_MARGIN = 152f;
    private static final long AVOID_TIMEOUT_NANOS = 100_000_000L;
    private static volatile float avoidTopEdge = Float.NaN;
    private static volatile long avoidUpdatedNanos;
    private float shiftY;
    private long lastShiftNanos;

    public static void avoidAbove(float topEdge) {
        avoidTopEdge = topEdge;
        avoidUpdatedNanos = System.nanoTime();
    }

    private float updateShift(long now, float screenHeight) {
        float target = 0f;
        float edge = avoidTopEdge;
        if (!Float.isNaN(edge) && now - avoidUpdatedNanos <= AVOID_TIMEOUT_NANOS)
            target = Math.max(0f, screenHeight - FIRST_BOTTOM_MARGIN - edge);

        float delta = lastShiftNanos == 0L ? 1f : Math.clamp((now - lastShiftNanos) / 16_666_666f, 0f, 3f);
        lastShiftNanos = now;
        shiftY += (target - shiftY) * Math.min(1f, 0.2f * delta);
        if (Math.abs(target - shiftY) < 0.05f)
            shiftY = target;
        return shiftY;
    }

    public void addNotification(String title, String message) {
        // Notification cards were removed (Wsamiaw style only); the history panel
        // still records everything announced through this sink.
        gg.llwvm.core.NotificationLog.add(title, message, true);
    }

    public void clear() {
    }

    private static void updateTargetOffsetsLocked() {
        float offset = 0;
        for (Notification notification : notifications) {
            notification.setTargetYOffset(offset);
            offset += 34;
        }
    }

    private static String sanitizeText(String value, int maxLength) {
        if (value == null || value.isEmpty())
            return "";
        if (value.length() <= maxLength)
            return value;

        int end = maxLength;
        if (Character.isHighSurrogate(value.charAt(end - 1)))
            end--;
        return value.substring(0, end);
    }

    private static class NotificationRenderEntry {
        Notification notification;
        float x;
        float y;

        void update(Notification notification, float x, float y) {
            this.notification = notification;
            this.x = x;
            this.y = y;
        }
    }
}

class Notification {
    private final String title;
    private final String message;
    private final long startTimeNanos;
    private float fadeProgress = 0.0f;
    private float yOffset = 0;
    private float targetYOffset = 0;
    private long lastUpdateNanos;
    private long elapsedMillis;
    private float cachedWidth = -1f;

    public Notification(String title, String message) {
        this.title = title;
        this.message = message;
        this.startTimeNanos = System.nanoTime();
        this.lastUpdateNanos = this.startTimeNanos;
    }

    private static Color alphaColor(int red, int green, int blue, int alpha) {
        return new Color(red, green, blue, Math.min(255, Math.max(0, alpha)));
    }

    public void update(long nowNanos) {
        long deltaNanos = nowNanos - lastUpdateNanos;
        float deltaTime = deltaNanos <= 0L ? 0.0f : deltaNanos / 1_000_000.0f;
        lastUpdateNanos = nowNanos;

        long ageNanos = nowNanos - startTimeNanos;
        elapsedMillis = ageNanos <= 0L ? 0L : ageNanos / 1_000_000L;

        if (elapsedMillis < 1200) {
            fadeProgress = Math.min(1.0f, fadeProgress + 0.006f * deltaTime);
        } else if (elapsedMillis > 6000) {
            fadeProgress = Math.max(0.0f, fadeProgress - 0.006f * deltaTime);
        }

        float smoothing = Math.min(1.0f, 0.03f * deltaTime);
        yOffset += (targetYOffset - yOffset) * smoothing;
    }

    public void setTargetYOffset(float targetYOffset) {
        this.targetYOffset = targetYOffset;
    }

    public float getYOffset() {
        return yOffset;
    }

    public boolean isExpired() {
        return fadeProgress == 0.0f && elapsedMillis > 6000;
    }

    public void renderEffects(NVGU vg, float x, float y) {
        float preferWidth = getPreferredWidth();
        float width = 28f + preferWidth;

        WsaTheme.renderPanelEffects(vg, x - preferWidth, y - 120, width, 58, WsaTheme.RADIUS_HUD, fadeProgress);
    }

    public void renderBody(NVGU vg, float x, float y) {
        int textAlpha = Math.min(255, (int) (fadeProgress * 255));
        Color textColor = alphaColor(255, 255, 255, textAlpha);

        float preferWidth = getPreferredWidth();
        float width = 28f + preferWidth;

        WsaTheme.renderPanel(vg, x - preferWidth, y - 120, width, 58, WsaTheme.RADIUS_HUD, fadeProgress);

        if (fadeProgress > 0.1) {
            NVGFonts.INTER_MEDIUM.drawText(title, x + 14 - preferWidth, y - 114, 24f, textColor, Alignment.LEFT_TOP, true);
            NVGFonts.INTER.drawText(message, x + 14 - preferWidth, y - 88, 19f, textColor, Alignment.LEFT_TOP, true);

            float progress = Math.max(0, Math.min(1, (6000 - elapsedMillis) / 6000f));
            float barWidth = progress * width - 8f;
            if (barWidth > 0) {
                Color faded = Interface.getFadedColor(0, 1);
                Color barColor = new Color(faded.getRed(), faded.getGreen(), faded.getBlue(), textAlpha);
                vg.roundedRectangle(x - preferWidth + 3.5f, y - 62, barWidth, 4f, 2f, barColor);
            }
        }
    }

    private float getPreferredWidth() {
        if (cachedWidth < 0f) {
            float messageWidth = NVGFonts.INTER.getWidth(message, 19f);
            float titleWidth = NVGFonts.INTER_MEDIUM.getWidth(title, 24f);
            cachedWidth = Math.max(messageWidth, titleWidth);
        }

        return cachedWidth;
    }
}
