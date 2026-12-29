package wsa.llwvm.hacks.features.render;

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
    private static final BooleanValue blockIcon = new BooleanValue("Block Icon", true);
    @Setting
    private static final BooleanValue healthText = new BooleanValue("Health Text", true);
    @Setting
    private static final FloatValue scale = new FloatValue("Scale", 1f, 0.7f, 1.5f, "x").step(0.05f);

    private static final float CLOSED_W = 108f;
    private static final float CLOSED_H = 28f;
    private static final float SCAFFOLD_W = 142f;
    private static final float SCAFFOLD_H = 36f;
    private static final float TARGET_W = 228f;
    private static final float TARGET_H = 54f;

    private static float curW = CLOSED_W;
    private static float curH = CLOSED_H;
    private static float curR = CLOSED_H / 2f;
    private static float appear;
    private static float contentAlpha;
    private static int lastMode = -1;
    private static long lastNanos;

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
        return "iPhone-style island with scaffold blocks and KillAura target HUD";
    }

    @Override
    public void onEnable() {
        float s = Math.max(0.5f, scale.get());
        appear = 0f;
        contentAlpha = 0f;
        lastMode = -1;
        lastNanos = 0L;
        curW = CLOSED_W * s;
        curH = CLOSED_H * s;
        curR = CLOSED_H * 0.5f * s;
        resetTargetVisuals();
    }

    @Override
    public void onDisable() {
        appear = 0f;
        contentAlpha = 0f;
        lastMode = -1;
        lastNanos = 0L;
        resetTargetVisuals();
    }

    @Override
    public void onWorld(WorldEvent event) {
        resetTargetVisuals();
    }

    /** True while KillAura's Target HUD is hosted inside the island. */
    public static boolean hostsTargetHud() {
        return ModuleManager.getModuleState(DynamicIsland.class) && targetHud.get()
                && ModuleManager.getModuleState(KillAura.class);
    }

    private static void resetTargetVisuals() {
        shownTargetId = null;
        shownHealth = 20f;
        ghostHealth = 20f;
        lastHealth = -1f;
        lastHurtTime = 0;
        hurtFlash = 0f;
        resetHeadRequest();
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

        int mode = targetActive ? 2 : scaffoldActive ? 1 : 0;
        if (mode != lastMode && lastMode != -1) {
            contentAlpha = Math.min(contentAlpha, 0.22f);
        }
        lastMode = mode;

        float s = Math.max(0.5f, scale.get());
        float targetW = (mode == 2 ? TARGET_W : mode == 1 ? SCAFFOLD_W : CLOSED_W) * s;
        float targetH = (mode == 2 ? TARGET_H : mode == 1 ? SCAFFOLD_H : CLOSED_H) * s;
        float targetR = (mode == 2 ? 21f : mode == 1 ? SCAFFOLD_H * 0.5f : CLOSED_H * 0.5f) * s;
        curW = WsaTheme.approach(curW, targetW, dt, 16f);
        curH = WsaTheme.approach(curH, targetH, dt, 16f);
        curR = WsaTheme.approach(curR, targetR, dt, 15f);
        contentAlpha = WsaTheme.approach(contentAlpha, mode == 0 ? 0f : 1f, dt, 15f);

        float w = Math.max(24f, curW);
        float h = Math.max(18f, curH);
        float r = Math.clamp(curR, 4f, Math.min(w, h) * 0.5f);
        float screenW = NanoVGManager.getScaledScreenWidth();
        float x = (screenW - w) * 0.5f;
        float y = 8f * s;

        final float fx = x;
        final float fy = y;
        final float fw = w;
        final float fh = h;
        final float fr = r;
        final int currentMode = mode;
        final LivingEntity currentTarget = target;

        HudLayout.begin(vg, HudLayout.DYNAMIC_ISLAND, x, y, w, h);
        try {
            vg.globalAlpha(Math.clamp(appear, 0f, 1f), () -> {
                boolean glass = WsaTheme.effectsEnabled();
                if (targetActive && hurtFlash > 0.02f) {
                    WsaTheme.glow(vg, fx - 1f, fy - 1f, fw + 2f, fh + 2f, fr, Theme.danger(),
                            Math.round(190f * hurtFlash));
                } else if (currentMode != 0) {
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

                // Glass stays genuinely translucent (frosted backdrop shows through);
                // the opaque fallback is used only when effects are disabled.
                int bodyTop = glass ? 112 : 255;
                int bodyBottom = glass ? 146 : 255;
                Color top = mixOpaque(Theme.panel(), Theme.accent(), glass ? 0.08f : 0f);
                Color bottom = Theme.input();
                vg.roundedRectangle(fx, fy, fw, fh, fr,
                        vg.linearGradient(fx, fy, fw, fh, Math.max(1f, fh),
                                withAlpha(top, bodyTop),
                                withAlpha(bottom, bodyBottom),
                                LinearGradientDirection.TOP_TO_BOTTOM));

                if (glass) {
                    vg.roundedRectangleBorder(fx, fy, fw, fh, fr, 1f,
                            withAlpha(Theme.mix(Theme.line(), Theme.accent(), 0.4f), 225), Border.INSIDE);
                    vg.line(fx + fr * 0.7f, fy + 0.5f, fx + fw - fr * 0.7f, fy + 0.5f, 1f,
                            withAlpha(Color.WHITE, 135));
                    vg.roundedRectangle(fx + 5f, fy + 1.4f, fw - 10f, Math.min(13f, fh * 0.36f), fr * 0.6f,
                            withAlpha(Color.WHITE, 22));
                } else {
                    vg.roundedRectangleBorder(fx, fy, fw, fh, fr, 1f, Theme.line(255), Border.INSIDE);
                }

                if (targetActive && hurtFlash > 0.02f) {
                    vg.roundedRectangleBorder(fx, fy, fw, fh, fr, 1.4f,
                            withAlpha(Theme.danger(), Math.round(225f * hurtFlash)), Border.INSIDE);
                }

                if (currentMode == 0) {
                    float pulse = 0.55f + 0.45f * (float) Math.sin(now / 1_000_000_000.0 * 1.8);
                    vg.circle(fx + fw * 0.5f, fy + fh * 0.5f, 2.6f * s,
                            withAlpha(Theme.accent(), Math.round(110f + 80f * pulse)));
                    return;
                }

                float alpha = Math.clamp(contentAlpha, 0f, 1f);
                vg.globalAlpha(alpha, () -> {
                    if (currentMode == 2 && currentTarget != null) {
                        drawTarget(vg, mc, currentTarget, fx, fy, fw, fh, s);
                    } else if (currentMode == 1) {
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

    private static void drawFallbackHead(NVGU vg, LivingEntity target, float x, float y, float size, float s) {
        vg.roundedRectangle(x, y, size, size, 9f * s, withAlpha(Theme.accent(), 95));
        String name = target.getName().getString();
        String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        WsaTheme.text(vg, initial, x + size * 0.5f, y + size * 0.5f, Theme.onAccent(), 255,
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
            vg.roundedRectangle(iconX, iconY, icon, icon, 5.5f * s, withAlpha(Theme.accent(), 55));
            String nm = stack.isEmpty() ? "B" : stack.getHoverName().getString();
            String initial = nm.isEmpty() ? "B" : nm.substring(0, 1).toUpperCase(Locale.ROOT);
            WsaTheme.text(vg, initial, iconX + icon * 0.5f, iconY + icon * 0.5f, Theme.accent(), 255,
                    icon * 0.46f, true, Alignment.CENTER_MIDDLE);
        }
        vg.roundedRectangleBorder(iconX, iconY, icon, icon, 5.5f * s, 1f,
                withAlpha(Theme.line(), 185), Border.INSIDE);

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
