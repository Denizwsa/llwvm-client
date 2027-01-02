package wsa.llwvm.hacks.features.render;

import gg.llwvm.feature.music.LyricsService;
import gg.llwvm.feature.music.MusicPlayer;
import gg.llwvm.gui.Theme;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import org.nvgu.util.LinearGradientDirection;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.feature.hud.HudLayout;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.combat.KillAura;
import wsa.llwvm.hacks.features.player.Scaffold;
import wsa.llwvm.mixin.injector.SpriteContentsAccessor;
import wsa.llwvm.utils.entity.StreamConverter;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;

/**
 * iPhone-style dynamic island pinned to the top-center HUD: shows scaffold
 * block count with the held block icon and embeds KillAura's Target HUD.
 */
public class DynamicIsland extends Module {
    @Setting
    private static final BooleanValue scaffold = new BooleanValue("Scaffold", true);
    @Setting
    private static final BooleanValue targetHud = new BooleanValue("Target HUD", true);
    @Setting
    private static final BooleanValue music = new BooleanValue("Music", true);
    @Setting
    private static final BooleanValue lyrics = new BooleanValue("Lyrics", true);
    @Setting
    private static final BooleanValue albumArt = new BooleanValue("Album Art", true);
    @Setting
    private static final BooleanValue blockIcon = new BooleanValue("Block Icon", true);
    @Setting
    private static final BooleanValue healthText = new BooleanValue("Health Text", true);
    @Setting
    private static final FloatValue scale = new FloatValue("Scale", 1f, 0.7f, 1.5f, "x").step(0.05f);

    private static final float CLOSED_W = 108f;
    private static final float CLOSED_H = 28f;
    private static final float SCAFFOLD_W = 142f;
    private static final float SCAFFOLD_H = 36f;
    private static final float MUSIC_W = 300f;
    private static final float MUSIC_H = 62f;
    private static final float TARGET_W = 228f;
    private static final float TARGET_H = 54f;
    private static final int MODE_IDLE = 0;
    private static final int MODE_SCAFFOLD = 1;
    private static final int MODE_MUSIC = 2;
    private static final int MODE_TARGET = 3;

    private static final Spring widthSpring = new Spring(CLOSED_W);
    private static final Spring heightSpring = new Spring(CLOSED_H);
    private static final Spring radiusSpring = new Spring(CLOSED_H / 2f);
    private static float appear;
    private static float contentAlpha;
    private static float popScale = 1f;
    private static float hurtShake;
    private static int lastMode = -1;
    private static long lastNanos;
    private static String artUrl = "";
    private static String artTexture = "";
    private static int lastLyricIndex = -1;
    private static float lyricReveal = 1f;
    private static String shownMusicKey = "";
    private static long musicKeySinceNanos;
    private static float targetSwitch;

    private static UUID shownTargetId;
    private static float shownHealth = 20f;
    private static float ghostHealth = 20f;
    private static float lastHealth = -1f;
    private static int lastHurtTime;
    private static float hurtFlash;

    private static final Map<String, byte[]> ITEM_PNG = new HashMap<>();
    private static final Set<String> ITEM_FAILED = new HashSet<>();

    private static final Map<UUID, Long> HEAD_FAILED_AT = new HashMap<>();
    private static UUID headRequestId;
    private static long headRequestGeneration;
    private static boolean headRequestPending;
    private static InputStream headPendingStream;

    public DynamicIsland() {
        super("Dynamic Island", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "iPhone-style island with scaffold, music lyrics and KillAura target HUD";
    }

    @Override
    public void onEnable() {
        float s = Math.max(0.5f, scale.get());
        appear = 0f;
        contentAlpha = 0f;
        popScale = 1f;
        lastMode = -1;
        lastNanos = 0L;
        widthSpring.reset(CLOSED_W * s);
        heightSpring.reset(CLOSED_H * s);
        radiusSpring.reset(CLOSED_H * 0.5f * s);
        resetTargetVisuals();
        resetMusicVisuals();
    }

    @Override
    public void onDisable() {
        appear = 0f;
        contentAlpha = 0f;
        popScale = 1f;
        lastMode = -1;
        lastNanos = 0L;
        widthSpring.reset(CLOSED_W);
        heightSpring.reset(CLOSED_H);
        radiusSpring.reset(CLOSED_H * 0.5f);
        resetTargetVisuals();
        resetMusicVisuals();
    }

    @Override
    public void onWorld(WorldEvent event) {
        resetTargetVisuals();
        resetMusicVisuals();
    }

    /** True while KillAura's Target HUD is hosted inside the island. */
    public static boolean hostsTargetHud() {
        return ModuleManager.getModuleState(DynamicIsland.class) && targetHud.get()
                && ModuleManager.getModuleState(KillAura.class);
    }

    /** True while the Spotify widget is hosted inside the island. */
    public static boolean hostsMusic() {
        return ModuleManager.getModuleState(DynamicIsland.class) && music.get();
    }

    private static void resetTargetVisuals() {
        shownTargetId = null;
        shownHealth = 20f;
        ghostHealth = 20f;
        lastHealth = -1f;
        lastHurtTime = 0;
        hurtFlash = 0f;
        hurtShake = 0f;
        targetSwitch = 0f;
        resetHeadRequest();
    }

    private static void resetMusicVisuals() {
        artUrl = "";
        artTexture = "";
        lastLyricIndex = -1;
        lyricReveal = 1f;
        shownMusicKey = "";
        musicKeySinceNanos = 0L;
    }

    private static final class Spring {
        float value;
        float velocity;

        Spring(float initial) {
            this.value = initial;
        }

        void reset(float v) {
            value = v;
            velocity = 0f;
        }

        float update(float target, float dt, float stiffness, float damping) {
            float force = (target - value) * stiffness;
            velocity = (velocity + force * dt) * (float) Math.exp(-damping * dt);
            value += velocity * dt;
            if (Math.abs(target - value) < 0.01f && Math.abs(velocity) < 0.05f) {
                value = target;
                velocity = 0f;
            }
            return value;
        }
    }

    private static void resetHeadRequest() {
        headRequestGeneration++;
        headRequestPending = false;
        closeQuietly(headPendingStream);
        headPendingStream = null;
    }

    private static void closeQuietly(InputStream stream) {
        if (stream == null) return;
        try {
            stream.close();
        } catch (IOException ignored) {
        }
    }

    private static LivingEntity resolveTarget(Minecraft mc) {
        if (!ModuleManager.getModuleState(KillAura.class)) return null;
        Entity entity = KillAura.closestEntity;
        if (entity instanceof LivingEntity living && living != mc.player
                && living.isAlive() && !living.isDeadOrDying()) {
            return living;
        }
        return null;
    }

    public static void render(NVGU vg) {
        if (vg == null || !ModuleManager.getModuleState(DynamicIsland.class)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;
        if (mc.gui == null || mc.gui.hud.isHidden()) return;

        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0.016f
                : Math.clamp((now - lastNanos) / 1_000_000_000f, 0.001f, 0.05f);
        lastNanos = now;
        appear = WsaTheme.approach(appear, 1f, dt, 12f);

        boolean scaffoldActive = scaffold.get() && ModuleManager.getModuleState(Scaffold.class);
        LivingEntity target = targetHud.get() ? resolveTarget(mc) : null;
        boolean targetActive = target != null;
        if (targetActive) updateTargetState(target, now, dt);

        String musicTitle = null;
        if (music.get()) {
            String active = MusicPlayer.activeTitle();
            if (active != null && !active.isBlank()) musicTitle = active;
        }
        boolean musicActive = musicTitle != null;
        if (musicActive && lyrics.get()) {
            MusicPlayer.ensureActiveLyrics();
        }

        boolean musicPlaying = musicActive && MusicPlayer.activePlaying();
        int mode = targetActive ? MODE_TARGET
                : musicActive && (musicPlaying || !scaffoldActive) ? MODE_MUSIC
                : scaffoldActive ? MODE_SCAFFOLD : MODE_IDLE;
        if (mode != lastMode && lastMode != -1) {
            contentAlpha = Math.min(contentAlpha, 0.22f);
            popScale = 0.55f;
        }
        lastMode = mode;

        float s = Math.max(0.5f, scale.get());
        float targetW = (mode == MODE_TARGET ? TARGET_W : mode == MODE_MUSIC ? MUSIC_W
                : mode == MODE_SCAFFOLD ? SCAFFOLD_W : CLOSED_W) * s;
        float targetH = (mode == MODE_TARGET ? TARGET_H : mode == MODE_MUSIC ? MUSIC_H
                : mode == MODE_SCAFFOLD ? SCAFFOLD_H : CLOSED_H) * s;
        float targetR = (mode == MODE_TARGET ? 21f : mode == MODE_MUSIC ? 22f
                : mode == MODE_SCAFFOLD ? SCAFFOLD_H * 0.5f : CLOSED_H * 0.5f) * s;

        float curW = widthSpring.update(targetW, dt, 170f, 19f);
        float curH = heightSpring.update(targetH, dt, 170f, 19f);
        float curR = radiusSpring.update(targetR, dt, 180f, 20f);
        popScale = WsaTheme.approach(popScale, 1f, dt, 11f);
        contentAlpha = WsaTheme.approach(contentAlpha, mode == MODE_IDLE ? 0f : 1f, dt, 15f);
        hurtShake = WsaTheme.approach(hurtShake, 0f, dt, 6f);
        targetSwitch = WsaTheme.approach(targetSwitch, 0f, dt, 13f);
        if (Math.abs(popScale - 1f) < 0.002f) popScale = 1f;
        if (targetSwitch < 0.002f) targetSwitch = 0f;

        float w = Math.max(24f, curW);
        float h = Math.max(18f, curH);
        float r = Math.clamp(curR, 4f, Math.min(w, h) * 0.5f);
        float screenW = NanoVGManager.getScaledScreenWidth();
        float x = (screenW - w) * 0.5f;
        float y = 8f * s;
        float pop = 1f + (Math.clamp(popScale, 0f, 1f) - 1f) * 0.12f;
        float pw = w * pop;
        float ph = h * pop;

        final float fx = x - (pw - w) * 0.5f
                + (hurtShake > 0.02f ? (float) Math.sin(now / 12_000_000.0) * 2.2f * hurtShake : 0f);
        final float fy = y - (ph - h) * 0.5f;
        final float fw = pw;
        final float fh = ph;
        final float fr = Math.clamp(r * pop, 4f, Math.min(fw, fh) * 0.5f);
        final int currentMode = mode;
        final LivingEntity currentTarget = target;
        final float fdt = dt;

        HudLayout.begin(vg, HudLayout.DYNAMIC_ISLAND, x, y, w, h);
        try {
            vg.globalAlpha(Math.clamp(appear, 0f, 1f), () -> {
                boolean glass = WsaTheme.effectsEnabled();
                if (currentMode == MODE_TARGET && hurtFlash > 0.02f) {
                    WsaTheme.glow(vg, fx - 1f, fy - 1f, fw + 2f, fh + 2f, fr, Theme.danger(),
                            Math.round(190f * hurtFlash));
                } else if (currentMode != MODE_IDLE) {
                    WsaTheme.glow(vg, fx, fy, fw, fh, fr, Theme.accent(),
                            Math.round(26f + 26f * Math.clamp(contentAlpha, 0f, 1f)));
                }

                if (glass) {
                    try {
                        vg.beginEffectBatch();
                        WsaTheme.renderPanelEffects(vg, fx, fy, fw, fh, fr, 0.94f);
                        vg.flushEffectBatch();
                    } catch (Exception ignored) {
                    }
                }

                // Material 3 tonal pill: frosted and translucent when effects are on,
                // fully opaque surface in Performance mode.
                int bodyAlpha = glass ? 104 : 255;
                vg.roundedRectangle(fx, fy, fw, fh, fr,
                        withAlpha(Theme.surfaceContainerHigh(), bodyAlpha));

                if (currentMode == MODE_TARGET && hurtFlash > 0.02f) {
                    vg.roundedRectangleBorder(fx, fy, fw, fh, fr, 1.4f,
                            withAlpha(Theme.danger(), Math.round(225f * hurtFlash)), Border.INSIDE);
                } else if (currentMode == MODE_MUSIC) {
                    vg.roundedRectangleBorder(fx, fy, fw, fh, fr, 1f,
                            withAlpha(Theme.accent(), Math.round(46f + 34f * Math.clamp(contentAlpha, 0f, 1f))),
                            Border.INSIDE);
                }

                if (currentMode == MODE_IDLE) {
                    float pulse = 0.55f + 0.45f * (float) Math.sin(now / 1_000_000_000.0 * 1.8);
                    vg.circle(fx + fw * 0.5f, fy + fh * 0.5f, 2.6f * s,
                            withAlpha(Theme.accent(), Math.round(110f + 80f * pulse)));
                    return;
                }

                float alpha = Math.clamp(contentAlpha, 0f, 1f);
                float switchFade = currentMode == MODE_TARGET ? Math.clamp(1f - targetSwitch, 0f, 1f) : 1f;
                vg.globalAlpha(alpha * switchFade, () -> {
                    if (currentMode == MODE_TARGET && currentTarget != null) {
                        float slide = targetSwitch * 9f * s;
                        drawTarget(vg, mc, currentTarget, fx + slide, fy, Math.max(20f, fw - slide), fh, s);
                    } else if (currentMode == MODE_MUSIC) {
                        drawMusic(vg, fx, fy, fw, fh, s, now, fdt);
                    } else if (currentMode == MODE_SCAFFOLD) {
                        drawScaffold(vg, mc, fx, fy, fw, fh, s);
                    }
                });
            });
        } finally {
            HudLayout.end(vg);
        }
    }

    private static void updateTargetState(LivingEntity target, long now, float dt) {
        float health = target.getHealth();
        UUID id = target.getUUID();
        int hurtTime = target.hurtTime;
        if (!id.equals(shownTargetId) || lastHealth < 0f) {
            if (shownTargetId != null && !id.equals(shownTargetId))
                targetSwitch = 1f;
            resetHeadRequest();
            shownTargetId = id;
            shownHealth = health;
            ghostHealth = health;
            lastHealth = health;
            lastHurtTime = hurtTime;
            hurtFlash = 0f;
        }
        boolean damaged = health < lastHealth - 0.01f
                || (hurtTime > lastHurtTime && hurtTime >= 8);
        if (damaged) {
            hurtFlash = 1f;
            hurtShake = 1f;
            ghostHealth = Math.max(ghostHealth, lastHealth);
        }
        lastHealth = health;
        lastHurtTime = hurtTime;

        shownHealth = WsaTheme.approach(shownHealth, health, dt, 18f);
        if (health > ghostHealth) {
            ghostHealth = health;
        } else {
            ghostHealth = WsaTheme.approach(ghostHealth, health, dt, 3.0f);
        }
        if (Math.abs(shownHealth - health) < 0.01f) shownHealth = health;
        if (Math.abs(ghostHealth - health) < 0.01f) ghostHealth = health;
        hurtFlash = WsaTheme.approach(hurtFlash, 0f, dt, 4.5f);
    }

    private static void drawTarget(NVGU vg, Minecraft mc, LivingEntity target,
                                   float x, float y, float w, float h, float s) {
        float pad = 7f * s;
        float head = 38f * s;
        float headX = x + pad;
        float headY = y + (h - head) * 0.5f;
        String face = ensureFaceTexture(vg, target);
        boolean drawn = false;
        if (face != null) {
            try {
                vg.texturedRoundedRectangle(headX, headY, head, head, 9f * s, face);
                drawn = true;
            } catch (Exception ignored) {
            }
        }
        if (!drawn) drawFallbackHead(vg, target, headX, headY, head, s);
        vg.roundedRectangleBorder(headX, headY, head, head, 9f * s, 1f,
                withAlpha(Theme.line(), 205), Border.INSIDE);

        float textX = headX + head + 9f * s;
        float right = x + w - pad - 2f * s;
        float maxHealth = Math.max(1f, target.getMaxHealth());

        String name = target.getName().getString();
        float nameSize = 11.5f * s;
        float hpReserve = healthText.get() ? 62f * s : 0f;
        float maxNameW = Math.max(24f, (right - textX) - hpReserve);
        name = fit(vg, name, NVGFonts.INTER_SEMIBOLD.getIdentifier(), nameSize, maxNameW);
        WsaTheme.text(vg, name, textX, y + 9.5f * s, Theme.text(), 255,
                nameSize, true, Alignment.LEFT_TOP);

        if (healthText.get()) {
            String hp = Math.round(shownHealth) + "/" + Math.round(maxHealth);
            WsaTheme.text(vg, hp, right, y + 10.5f * s, Theme.muted(), 235,
                    9.5f * s, false, Alignment.RIGHT_TOP);
        }

        float barX = textX;
        float barW = Math.max(12f, right - textX);
        float barY = y + 26.5f * s;
        float barH = 5.5f * s;
        float actualRatio = Math.clamp(shownHealth / maxHealth, 0f, 1f);
        float ghostRatio = Math.clamp(Math.max(ghostHealth, shownHealth) / maxHealth, 0f, 1f);
        vg.roundedRectangle(barX, barY, barW, barH, barH * 0.5f, withAlpha(Theme.track(), 225));
        if (ghostRatio > actualRatio + 0.002f) {
            vg.roundedRectangle(barX, barY, Math.max(barH, barW * ghostRatio), barH, barH * 0.5f,
                    withAlpha(Theme.danger(), 185));
        }
        if (actualRatio > 0.001f) {
            Color fill = actualRatio > 0.5f ? Theme.ok()
                    : actualRatio > 0.25f ? Theme.accent() : Theme.danger();
            vg.roundedRectangle(barX, barY, Math.max(barH, barW * actualRatio), barH, barH * 0.5f, fill);
            vg.line(barX + barH * 0.5f, barY + 0.6f, barX + Math.max(barH, barW * actualRatio) - barH * 0.5f,
                    barY + 0.6f, 0.8f, withAlpha(Color.WHITE, 70));
        }

        if (mc.player != null) {
            float dist = mc.player.distanceTo(target);
            WsaTheme.text(vg, String.format(Locale.ROOT, "%.1f m", dist), textX, y + 37f * s,
                    Theme.muted(), 185, 8.5f * s, false, Alignment.LEFT_TOP);
        }
    }

    private static void drawMusic(NVGU vg, float x, float y, float w, float h, float s,
                                  long now, float dt) {
        float pad = 8f * s;
        float art = Math.max(20f, h - pad * 2f);
        float artX = x + pad;
        float artY = y + pad;
        boolean artDrawn = false;
        if (albumArt.get()) {
            String tex = ensureArtTexture(vg);
            if (tex != null) {
                try {
                    vg.texturedRoundedRectangle(artX, artY, art, art, 12f * s, tex);
                    artDrawn = true;
                } catch (Exception ignored) {
                }
            }
        }
        if (!artDrawn) {
            vg.roundedRectangle(artX, artY, art, art, 12f * s, Theme.primaryContainer());
            drawMusicFallbackIcon(vg, artX + art * 0.5f, artY + art * 0.5f, art * 0.42f,
                    MusicPlayer.activePlaying());
        }
        vg.roundedRectangleBorder(artX, artY, art, art, 12f * s, 1f,
                withAlpha(Theme.line(), 190), Border.INSIDE);

        boolean playing = MusicPlayer.activePlaying();
        String musicKey = MusicPlayer.activeKey();
        if (!musicKey.equals(shownMusicKey)) {
            shownMusicKey = musicKey;
            musicKeySinceNanos = now;
            lastLyricIndex = -1;
            lyricReveal = 1f;
        }
        float eqW = 20f * s;
        float textX = artX + art + 10f * s;
        float textRight = x + w - pad - eqW - 8f * s;
        float textW = Math.max(24f, textRight - textX);
        String title = MusicPlayer.activeTitle();
        if (title == null) title = "";
        String artist = MusicPlayer.activeArtist();
        if (artist == null) artist = "";
        drawMarqueeTitle(vg, title, textX, y + 9f * s, textW, 11.2f * s, now);
        WsaTheme.text(vg, fit(vg, artist.isBlank() ? (MusicPlayer.activeSpotify() ? "Spotify" : "Local library") : artist,
                        NVGFonts.INTER.getIdentifier(), 8.6f * s, textW),
                textX, y + 25f * s, Theme.muted(), 215, 8.6f * s, false, Alignment.LEFT_TOP);

        LyricsService.Lyrics currentLyrics = lyrics.get() ? LyricsService.current() : null;
        String thirdLine = null;
        boolean lyricLine = false;
        if (currentLyrics != null && !currentLyrics.lines().isEmpty()) {
            long pos = MusicPlayer.activePositionMs();
            if (currentLyrics.synced()) {
                int idx = currentLyrics.indexAt(pos);
                if (idx >= 0 && idx < currentLyrics.lines().size()) {
                    if (idx != lastLyricIndex) {
                        lastLyricIndex = idx;
                        lyricReveal = 0f;
                    }
                    thirdLine = currentLyrics.lines().get(idx).text();
                    lyricLine = true;
                } else {
                    lastLyricIndex = -1;
                    lyricReveal = 1f;
                }
            } else {
                long dur = MusicPlayer.activeDurationMs();
                float progress = dur > 0L
                        ? Math.clamp((float) pos / (float) dur, 0f, 1f) : 0f;
                int idx = Math.min(currentLyrics.lines().size() - 1,
                        Math.max(0, (int) Math.floor(progress * currentLyrics.lines().size()) - 1));
                if (idx != lastLyricIndex) {
                    lastLyricIndex = idx;
                    lyricReveal = 0f;
                }
                thirdLine = currentLyrics.lines().get(idx).text();
                lyricLine = true;
            }
        } else {
            lastLyricIndex = -1;
            lyricReveal = 1f;
        }
        lyricReveal = WsaTheme.approach(lyricReveal, 1f, dt, 9f);
        if (!lyricLine) {
            String album = MusicPlayer.activeAlbum();
            thirdLine = album == null || album.isBlank() ? "Now playing" : album;
        }
        if (thirdLine != null && !thirdLine.isBlank()) {
            float reveal = Math.clamp(lyricReveal, 0f, 1f);
            float slide = (1f - reveal) * 3.5f * s;
            WsaTheme.text(vg, fit(vg, thirdLine,
                            lyricLine ? NVGFonts.INTER_MEDIUM.getIdentifier() : NVGFonts.INTER.getIdentifier(),
                            9.2f * s, textW),
                    textX, y + 41f * s + slide,
                    lyricLine ? Theme.accent() : Theme.muted(),
                    lyricLine ? Math.round(110f + 140f * reveal) : 185,
                    9.2f * s, lyricLine, Alignment.LEFT_TOP);
        }

        // Animated equalizer bars: four slim bars drifting only while playing.
        float eqX = x + w - pad - eqW;
        float eqCenter = y + h * 0.46f;
        float barW = 2.6f * s;
        float gap = (eqW - barW * 4f) / 3f;
        float phase = (float) (now / 1_000_000_000.0);
        for (int i = 0; i < 4; i++) {
            float energy = playing
                    ? 0.28f + 0.72f * Math.abs((float) Math.sin(phase * (4.4f + i * 0.7f) + i * 1.37f))
                    : 0.16f;
            float barH = Math.max(2.4f * s, h * 0.42f * energy);
            float bx = eqX + i * (barW + gap);
            vg.roundedRectangle(bx, eqCenter - barH * 0.5f, barW, barH, barW * 0.5f,
                    withAlpha(playing ? Theme.accent() : Theme.muted(), playing ? 235 : 140));
        }

        long duration = MusicPlayer.activeDurationMs();
        long position = MusicPlayer.activePositionMs();
        float ratio = duration > 0L ? Math.clamp((float) position / (float) duration, 0f, 1f) : 0f;
        float lineY = y + h - 6f * s;
        float lineX = textX;
        float lineW = Math.max(10f, x + w - pad - lineX);
        vg.roundedRectangle(lineX, lineY, lineW, 2.4f * s, 1.2f * s,
                withAlpha(Theme.track(), 210));
        if (ratio > 0f) {
            vg.roundedRectangle(lineX, lineY, Math.max(2.4f * s, lineW * ratio), 2.4f * s,
                    1.2f * s, withAlpha(Theme.accent(), 235));
        }
    }

    private static String ensureArtTexture(NVGU vg) {
        String url = MusicPlayer.activeImageUrl();
        byte[] bytes = MusicPlayer.activeArtworkBytes();
        if (url == null || url.isBlank() || bytes == null || bytes.length == 0) {
            artUrl = "";
            artTexture = "";
            return null;
        }
        if (!url.equals(artUrl)) {
            artUrl = url;
            artTexture = "llwvm-art-" + Integer.toHexString(url.hashCode());
        }
        if (artTexture.isBlank()) return null;
        if (vg.hasTexture(artTexture)) return artTexture;
        try {
            vg.createTexture(artTexture, new ByteArrayInputStream(bytes));
        } catch (Exception ignored) {
            return null;
        }
        return vg.hasTexture(artTexture) ? artTexture : null;
    }

    private static void drawMusicFallbackIcon(NVGU vg, float cx, float cy, float size, boolean playing) {
        float pulse = playing ? 0.7f : 0.45f;
        vg.circle(cx, cy, size * 0.42f, withAlpha(Theme.onPrimaryContainer(), Math.round(60f * pulse)));
        vg.roundedRectangle(cx - size * 0.36f, cy - size * 0.28f, size * 0.72f, size * 0.56f,
                size * 0.18f, withAlpha(Theme.onPrimaryContainer(), 230));
        vg.circle(cx - size * 0.17f, cy + size * 0.16f, size * 0.11f,
                withAlpha(Theme.onPrimaryContainer(), 230));
        vg.circle(cx + size * 0.17f, cy + size * 0.10f, size * 0.11f,
                withAlpha(Theme.onPrimaryContainer(), 230));
        vg.line(cx - size * 0.06f, cy + size * 0.16f, cx - size * 0.06f, cy - size * 0.14f,
                size * 0.08f, withAlpha(Theme.onPrimaryContainer(), 230));
        vg.line(cx + size * 0.28f, cy + size * 0.10f, cx + size * 0.28f, cy - size * 0.20f,
                size * 0.08f, withAlpha(Theme.onPrimaryContainer(), 230));
        vg.line(cx - size * 0.06f, cy - size * 0.14f, cx + size * 0.28f, cy - size * 0.20f,
                size * 0.08f, withAlpha(Theme.onPrimaryContainer(), 230));
    }

    private static void drawMarqueeTitle(NVGU vg, String title, float x, float y, float maxW,
                                         float size, long now) {
        if (title == null || title.isEmpty()) return;
        String font = NVGFonts.INTER_SEMIBOLD.getIdentifier();
        float textW = vg.textWidth(title, font, size);
        if (textW <= maxW) {
            WsaTheme.text(vg, title, x, y, Theme.text(), 255, size, true, Alignment.LEFT_TOP);
            return;
        }
        final float clipH = size * 1.75f;
        float gap = size * 1.8f;
        float span = textW + gap;
        float elapsed = musicKeySinceNanos == 0L ? 0f
                : Math.max(0f, (now - musicKeySinceNanos) / 1_000_000_000f);
        float offset = elapsed > 1.1f ? ((elapsed - 1.1f) * 24f * Math.max(0.7f, size / 11.2f)) % span : 0f;
        vg.scissor(x, y - 1f, maxW, clipH, () -> {
            WsaTheme.text(vg, title, x - offset, y, Theme.text(), 255, size, true, Alignment.LEFT_TOP);
            float second = span - offset;
            if (second < maxW) {
                WsaTheme.text(vg, title, x + second, y, Theme.text(), 255, size, true, Alignment.LEFT_TOP);
            }
        });
    }

    private static void drawFallbackHead(NVGU vg, LivingEntity target, float x, float y, float size, float s) {
        vg.roundedRectangle(x, y, size, size, 10f * s, Theme.primaryContainer());
        String name = target.getName().getString();
        String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        WsaTheme.text(vg, initial, x + size * 0.5f, y + size * 0.5f, Theme.onPrimaryContainer(), 255,
                size * 0.44f, true, Alignment.CENTER_MIDDLE);
    }

    private static void drawScaffold(NVGU vg, Minecraft mc, float x, float y, float w, float h, float s) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        int count = Scaffold.countUsableHotbarBlocks(player.getInventory());
        if (count <= 0) count = Scaffold.countUsableInventoryBlocks(player.getInventory());
        ItemStack stack = scaffoldStack(player);

        String countStr = String.valueOf(Math.max(0, count));
        float countSize = 13f * s;
        String blockFont = NVGFonts.INTER_SEMIBOLD.getIdentifier();
        float countW = vg.textWidth(countStr, blockFont, countSize);
        String label = "blocks";
        float labelSize = 9f * s;
        float labelW = vg.textWidth(label, NVGFonts.INTER.getIdentifier(), labelSize);
        float icon = 22f * s;
        float gap = 5f * s;
        float total = icon + 8f * s + countW + gap + labelW;
        float startX = x + Math.max(8f * s, (w - total) * 0.5f);
        float iconX = startX;
        float iconY = y + (h - icon) * 0.5f;

        String tex = blockIcon.get() ? ensureItemTexture(vg, stack) : null;
        if (tex != null) {
            try {
                vg.texturedRoundedRectangle(iconX, iconY, icon, icon, 5.5f * s, tex);
            } catch (Exception ignored) {
                tex = null;
            }
        }
        if (tex == null) {
            vg.roundedRectangle(iconX, iconY, icon, icon, 6f * s, Theme.primaryContainer());
            String nm = stack.isEmpty() ? "B" : stack.getHoverName().getString();
            String initial = nm.isEmpty() ? "B" : nm.substring(0, 1).toUpperCase(Locale.ROOT);
            WsaTheme.text(vg, initial, iconX + icon * 0.5f, iconY + icon * 0.5f,
                    Theme.onPrimaryContainer(), 255, icon * 0.46f, true, Alignment.CENTER_MIDDLE);
        }

        float textX = iconX + icon + 8f * s;
        WsaTheme.text(vg, countStr, textX, y + h * 0.5f, count > 0 ? Theme.text() : Theme.danger(), 255,
                countSize, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, label, textX + countW + gap, y + h * 0.5f + 0.5f * s, Theme.muted(), 220,
                labelSize, false, Alignment.LEFT_MIDDLE);
    }

    private static ItemStack scaffoldStack(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (!main.isEmpty() && main.getItem() instanceof BlockItem blockItem
                && Scaffold.isScaffoldBlock(blockItem.getBlock())) {
            return main;
        }
        var inventory = player.getInventory();
        for (int i = 0; i < Math.min(9, inventory.getContainerSize()); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem
                    && Scaffold.isScaffoldBlock(blockItem.getBlock())) {
                return stack;
            }
        }
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty() && offhand.getItem() instanceof BlockItem blockItem
                && Scaffold.isScaffoldBlock(blockItem.getBlock())) {
            return offhand;
        }
        return main;
    }

    private static String ensureItemTexture(NVGU vg, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId == null) return null;
        String key = itemId.toString();
        if (ITEM_FAILED.contains(key)) return null;
        String texture = "llwvm-item-" + key.replace(':', '_').replace('/', '_');
        if (vg.hasTexture(texture)) return texture;
        byte[] png = ITEM_PNG.get(key);
        if (png == null) {
            png = buildItemPng(stack);
            if (png == null) {
                ITEM_FAILED.add(key);
                return null;
            }
            ITEM_PNG.put(key, png);
        }
        try {
            vg.createTexture(texture, new ByteArrayInputStream(png));
            return vg.hasTexture(texture) ? texture : null;
        } catch (RuntimeException ignored) {
            ITEM_PNG.remove(key);
            ITEM_FAILED.add(key);
            return null;
        }
    }

    private static byte[] buildItemPng(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        try {
            ItemStackRenderState state = new ItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.GUI,
                    mc.level, mc.player, 0);
            Material.Baked material = state.pickParticleMaterial(RandomSource.create(0L));
            if (material == null) return null;
            TextureAtlasSprite sprite = material.sprite();
            if (sprite == null) return null;
            SpriteContents contents = sprite.contents();
            if (contents == null) return null;
            com.mojang.blaze3d.platform.NativeImage image =
                    ((SpriteContentsAccessor) contents).krs$getOriginalImage();
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) return null;
            int frameW = Math.max(1, contents.width());
            int frameH = Math.max(1, contents.height());
            int w = Math.min(image.getWidth(), frameW);
            int h = Math.min(image.getHeight(), frameH);
            BufferedImage src = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            for (int yy = 0; yy < h; yy++) {
                for (int xx = 0; xx < w; xx++) {
                    src.setRGB(xx, yy, image.getPixel(xx, yy));
                }
            }
            BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(src, 0, 0, 64, 64, null);
            g.dispose();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String ensureFaceTexture(NVGU vg, LivingEntity target) {
        if (!(target instanceof Player player)) return null;
        UUID id = player.getUUID();
        String key = "llwvm-island-head-" + id.toString().toLowerCase(Locale.ROOT);
        if (vg.hasTexture(key)) return key;

        if (id.equals(headRequestId) && headPendingStream != null) {
            InputStream stream = headPendingStream;
            headPendingStream = null;
            try {
                vg.createTexture(key, stream);
            } catch (Exception ignored) {
            } finally {
                closeQuietly(stream);
            }
            if (vg.hasTexture(key)) {
                HEAD_FAILED_AT.remove(id);
                return key;
            }
            HEAD_FAILED_AT.put(id, System.currentTimeMillis());
            return null;
        }

        Long failedAt = HEAD_FAILED_AT.get(id);
        if (failedAt != null && System.currentTimeMillis() - failedAt < 30_000L) return null;
        if (id.equals(headRequestId) && headRequestPending) return null;

        headRequestId = id;
        long generation = ++headRequestGeneration;
        headRequestPending = true;
        StreamConverter.getPlayerFaceAsInputStream(player, stream -> {
            if (generation != headRequestGeneration || !id.equals(headRequestId)) {
                closeQuietly(stream);
                return;
            }
            headRequestPending = false;
            if (stream == null) {
                HEAD_FAILED_AT.put(id, System.currentTimeMillis());
                return;
            }
            closeQuietly(headPendingStream);
            headPendingStream = stream;
        });
        return null;
    }

    private static String fit(NVGU vg, String text, String font, float size, float maxW) {
        if (text == null) return "";
        if (vg.textWidth(text, font, size) <= maxW) return text;
        String fitted = text;
        while (fitted.length() > 1 && vg.textWidth(fitted + "…", font, size) > maxW) {
            fitted = fitted.substring(0, fitted.length() - 1);
        }
        return fitted + "…";
    }

    private static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.clamp(alpha, 0, 255));
    }

    private static Color mixOpaque(Color from, Color to, float t) {
        Color mixed = Theme.mix(from, to, t);
        return new Color(mixed.getRed(), mixed.getGreen(), mixed.getBlue(), 255);
    }
}
