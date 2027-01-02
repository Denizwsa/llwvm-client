package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.feature.music.LyricsService;
import gg.llwvm.feature.music.MusicPlayer;
import gg.llwvm.feature.music.SpotifyService;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import wsa.llwvm.Client;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Native Material 3 Spotify + local music player. No web UI is embedded. */
public final class MusicScreen extends Screen {
    private enum Page { HOME, SEARCH, PLAYLISTS, LIKED, LOCAL, DETAIL }

    private record Hit(float x, float y, float w, float h, String id) {
    }

    private final Screen previous;
    private Page page = Page.HOME;
    private Page detailReturn = Page.PLAYLISTS;
    private final List<Hit> hits = new ArrayList<>();
    private final List<SpotifyService.Track> shownTracks = new ArrayList<>();
    private final List<SpotifyService.Playlist> shownPlaylists = new ArrayList<>();
    private final List<SpotifyService.Album> shownAlbums = new ArrayList<>();
    private final List<SpotifyService.Artist> shownArtists = new ArrayList<>();
    private final List<MusicPlayer.Track> shownLocal = new ArrayList<>();

    private float mouseX = -1000f;
    private float mouseY = -1000f;
    private float guiW;
    private float guiH;
    private float winX, winY, winW, winH;
    private float sidebarW, contentX, contentY, contentW, contentH;
    private float barX, barY, barW, barH;
    private float listTop, listBottom, scroll, maxScroll;
    private float searchX, searchY, searchW, searchH;
    private float seekX, seekW;
    private float volX, volW;
    private float lastSeekRatio = -1f;
    private float lastVolume = -1f;
    private boolean draggingSeek;
    private boolean draggingVolume;
    private boolean lyricsOpen;

    private boolean searchFocused;
    private String searchText = "";
    private long searchDueAt;
    private long openedAt = System.currentTimeMillis();
    private String artUrl = "";
    private String artTexture = "";
    private final java.util.HashMap<String, String> texCache = new java.util.HashMap<>();

    public MusicScreen(Screen previous) {
        super(Component.literal("Music Player"));
        this.previous = previous;
    }

    public static void open(Screen previous) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) mc.gui.setScreen(new MusicScreen(previous));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void onClose() {
        closeToPrevious();
    }

    private void closeToPrevious() {
        setSearchFocused(false);
        if (minecraft != null) minecraft.gui.setScreen(previous);
    }

    private void setSearchFocused(boolean focused) {
        if (searchFocused == focused) return;
        searchFocused = focused;
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused);
    }

    private void setPage(Page next) {
        if (next == null) return;
        if (next == Page.DETAIL && page != Page.DETAIL) detailReturn = page;
        page = next;
        scroll = 0f;
        if (next == Page.SEARCH) {
            setSearchFocused(true);
        } else {
            setSearchFocused(false);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            mouseX = NanoVGManager.toScaledMouseX(
                    minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            mouseY = NanoVGManager.toScaledMouseY(
                    minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        hits.clear();
        shownTracks.clear();
        shownPlaylists.clear();
        shownAlbums.clear();
        shownArtists.clear();
        shownLocal.clear();
        maxScroll = 0f;
        if (SpotifyService.connected()) {
            SpotifyService.loadLibrary();
            SpotifyService.ensureDevicesLoaded();
        }
        long now = System.currentTimeMillis();
        if (searchDueAt > 0L && now >= searchDueAt) {
            searchDueAt = 0L;
            SpotifyService.search(searchText);
        }
        computeLayout();
        float open = WsaTheme.easeEmphasizedDecelerate((now - openedAt) / 180f);
        Theme.backdrop(vg, guiW, guiH, 12f, Math.round(122f * Math.clamp(open, 0f, 1f)));
        vg.globalAlpha(GuiKit.glass() ? 0.42f + 0.58f * open : 1f, () -> {
            drawShell(vg);
            drawSidebar(vg);
            drawHeader(vg);
            vg.scissor(contentX - 4f, contentY - 4f, contentW + 8f, contentH + 8f,
                    () -> drawContent(vg));
            drawNowPlayingBar(vg);
        });
    }

    private void computeLayout() {
        winX = 14f;
        winY = 14f;
        winW = Math.max(420f, guiW - 28f);
        winH = Math.max(280f, guiH - 28f);
        sidebarW = Math.clamp(winW * 0.175f, 166f, 208f);
        contentX = winX + sidebarW + 18f;
        contentW = Math.max(220f, winW - sidebarW - 36f);
        float headerY = winY + 16f;
        float headerH = 46f;
        barX = contentX;
        barW = contentW;
        barH = Math.min(104f, Math.max(80f, winH * 0.16f));
        barY = winY + winH - barH - 12f;
        contentY = headerY + headerH + 6f;
        contentH = Math.max(40f, barY - 8f - contentY);
    }

    private void drawShell(NVGU vg) {
        Color shell = GuiKit.glass()
                ? Theme.mix(Theme.surfaceContainerLow(), Theme.primaryContainer(), 0.07f)
                : Theme.surfaceContainerLow();
        vg.roundedRectangle(winX, winY, winW, winH, 24f, GuiKit.surface(shell, 172));
        vg.roundedRectangleBorder(winX, winY, winW, winH, 24f, 1f,
                Theme.outlineVariant(GuiKit.glass() ? 112 : 130), Border.INSIDE);
    }

    private void drawSidebar(NVGU vg) {
        float sx = winX;
        float sy = winY;
        float sw = sidebarW;
        float sh = winH;
        GuiKit.card(vg, sx + 8f, sy + 8f, sw - 12f, sh - 16f, 20f, Theme.input(), 150, 130);
        GuiKit.icon(vg, MaterialIcon.MUSIC_NOTE, sx + 30f, sy + 34f, 17f, WsaTheme.accent(), 240,
                Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, "Llwvm Music", sx + 46f, sy + 34f, WsaTheme.text(), 245, 13f, true,
                Alignment.LEFT_MIDDLE);
        WsaTheme.label(vg, "PLAYER", sx + 46f, sy + 46f, WsaTheme.muted(), 170);

        String[][] items = {
                {"HOME", "Home", MaterialIcon.HOME},
                {"SEARCH", "Search", MaterialIcon.SEARCH},
                {"PLAYLISTS", "Playlists", MaterialIcon.LIBRARY_MUSIC},
                {"LIKED", "Liked Songs", MaterialIcon.HEART},
                {"LOCAL", "Local Files", MaterialIcon.FOLDER_OPEN}
        };
        float iy = sy + 70f;
        float ix = sx + 14f;
        float iw = sw - 26f;
        for (String[] item : items) {
            boolean active = page == Page.valueOf(item[0])
                    || (page == Page.DETAIL && detailReturn == Page.valueOf(item[0]));
            boolean hover = contains(ix, iy, iw, 36f, mouseX, mouseY);
            if (active) {
                vg.roundedRectangle(ix, iy, iw, 36f, 18f, Theme.secondaryContainer(235));
                GuiKit.icon(vg, item[2], ix + 20f, iy + 18f, 13f,
                        Theme.onSecondaryContainer(), 240, Alignment.CENTER_MIDDLE);
                WsaTheme.text(vg, item[1], ix + 38f, iy + 18f, Theme.onSecondaryContainer(), 245,
                        10.5f, true, Alignment.LEFT_MIDDLE);
            } else {
                if (hover) vg.roundedRectangle(ix, iy, iw, 36f, 18f, Theme.onSurface(16));
                GuiKit.icon(vg, item[2], ix + 20f, iy + 18f, 13f, WsaTheme.muted(), 220,
                        Alignment.CENTER_MIDDLE);
                WsaTheme.text(vg, item[1], ix + 38f, iy + 18f, hover ? WsaTheme.text() : WsaTheme.muted(),
                        230, 10.5f, false, Alignment.LEFT_MIDDLE);
            }
            hits.add(new Hit(ix, iy, iw, 36f, "NAV:" + item[0]));
            iy += 42f;
        }

        SpotifyService.Status st = SpotifyService.status();
        boolean connected = st == SpotifyService.Status.CONNECTED;
        boolean busy = st == SpotifyService.Status.CONNECTING;
        String spotifyError = connected ? SpotifyService.errorMessage() : "";
        float cardH = spotifyError.isBlank() ? 72f : 90f;
        float cy = sy + sh - cardH - 18f;
        float cx = sx + 14f;
        float cw = sw - 26f;
        vg.roundedRectangle(cx, cy, cw, cardH, 16f,
                GuiKit.surface(Theme.surfaceContainerHigh(), 165));
        if (connected) {
            SpotifyService.Profile profile = SpotifyService.profile();
            String name = profile != null && profile.name() != null && !profile.name().isBlank()
                    ? profile.name() : "Spotify";
            GuiKit.avatar(vg, cx + 22f, cy + 24f, 12f, name, true);
            WsaTheme.label(vg, "SPOTIFY", cx + 42f, cy + 16f, WsaTheme.ok(), 225);
            WsaTheme.text(vg, GuiKit.fit(vg, name, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.2f, cw - 50f),
                    cx + 42f, cy + 30f, WsaTheme.text(), 240, 10.2f, true, Alignment.LEFT_MIDDLE);
            if (!spotifyError.isBlank()) {
                WsaTheme.text(vg, GuiKit.fit(vg, spotifyError, NVGFonts.INTER.getIdentifier(), 8.2f, cw - 20f),
                        cx + 10f, cy + 46f, WsaTheme.danger(), 225, 8.2f, false,
                        Alignment.LEFT_MIDDLE);
            }
        } else {
            GuiKit.icon(vg, busy ? MaterialIcon.RELOAD : MaterialIcon.MUSIC_NOTE,
                    cx + 22f, cy + 24f, 14f, busy ? WsaTheme.accent() : WsaTheme.muted(), 230,
                    Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, busy ? "Waiting for login…" : "Spotify offline",
                    cx + 42f, cy + 23f, busy ? WsaTheme.accent() : WsaTheme.muted(), 230, 9.8f,
                    true, Alignment.LEFT_MIDDLE);
        }
        float btnY = cy + cardH - 27f;
        float btnX = cx + 10f;
        float btnW = cw - 20f;
        boolean hover = contains(btnX, btnY, btnW, 20f, mouseX, mouseY);
        Color fill = connected ? (hover ? Theme.onSurface(24) : Theme.onSurface(12))
                : (hover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary());
        vg.roundedRectangle(btnX, btnY, btnW, 20f, 10f, fill);
        WsaTheme.text(vg, connected ? "Disconnect" : (busy ? "Cancel" : "Connect Spotify"),
                btnX + btnW / 2f, btnY + 10f, connected ? WsaTheme.text() : Theme.onAccent(),
                240, 8.8f, true, Alignment.CENTER_MIDDLE);
        hits.add(new Hit(btnX, btnY, btnW, 20f, "CONNECT"));
    }

    private String pageTitle() {
        if (page == Page.DETAIL) {
            SpotifyService.Detail d = SpotifyService.detail();
            return d == null ? "Loading" : switch (d.kind()) {
                case "album" -> "Album";
                case "artist" -> "Artist";
                default -> "Playlist";
            };
        }
        return switch (page) {
            case HOME -> "Home";
            case SEARCH -> "Search";
            case PLAYLISTS -> "Your Playlists";
            case LIKED -> "Liked Songs";
            case LOCAL -> "Local Library";
            default -> "Music";
        };
    }

    private void drawHeader(NVGU vg) {
        float tx = contentX;
        float ty = winY + 22f;
        WsaTheme.text(vg, pageTitle(), tx, ty, WsaTheme.text(), 250, 18f, true,
                Alignment.LEFT_TOP);
        String sub = switch (page) {
            case HOME -> "Everything from Spotify and your local library";
            case SEARCH -> "Find songs, albums, artists and playlists";
            case PLAYLISTS -> "Your Spotify playlists";
            case LIKED -> "Tracks saved to your library";
            case LOCAL -> "MP3 and WAV files in llwvm/music";
            default -> "Spotify";
        };
        boolean showDevice = SpotifyService.connected();
        float devicePillW = showDevice ? Math.min(146f, Math.max(86f, contentW * 0.26f)) : 0f;
        float subMax = Math.max(80f, contentW - 120f - (showDevice ? devicePillW + 12f : 0f));
        WsaTheme.text(vg, GuiKit.fit(vg, sub, NVGFonts.INTER.getIdentifier(), 9.6f, subMax),
                tx, ty + 24f, WsaTheme.muted(), 210, 9.6f, false, Alignment.LEFT_TOP);
        float closeS = 36f;
        float cx = winX + winW - 18f - closeS;
        float cy = winY + 16f;
        if (showDevice) {
            float pillH = 26f;
            float pillX = cx - 10f - devicePillW;
            float pillY = cy + (closeS - pillH) / 2f;
            boolean pillHover = contains(pillX, pillY, devicePillW, pillH, mouseX, mouseY);
            vg.roundedRectangle(pillX, pillY, devicePillW, pillH, pillH / 2f,
                    pillHover ? Theme.onSurface(24)
                            : GuiKit.surface(Theme.surfaceContainerHighest(), 180));
            vg.roundedRectangleBorder(pillX, pillY, devicePillW, pillH, pillH / 2f, 1f,
                    pillHover ? Theme.primary(150) : Theme.outlineVariant(120), Border.INSIDE);
            String deviceText = "Device: " + SpotifyService.deviceLabel();
            WsaTheme.text(vg, GuiKit.fit(vg, deviceText, NVGFonts.INTER.getIdentifier(), 8.6f,
                            devicePillW - 16f), pillX + devicePillW / 2f, pillY + pillH / 2f,
                    pillHover ? WsaTheme.text() : WsaTheme.muted(), 235, 8.6f, true,
                    Alignment.CENTER_MIDDLE);
            hits.add(new Hit(pillX, pillY, devicePillW, pillH, "DEVICE"));
        }
        boolean closeHover = contains(cx, cy, closeS, closeS, mouseX, mouseY);
        GuiKit.iconButton(vg, cx + closeS / 2f, cy + closeS / 2f, closeS, MaterialIcon.CLOSE,
                false, closeHover, false);
        hits.add(new Hit(cx, cy, closeS, closeS, "CLOSE"));
    }

    private void drawContent(NVGU vg) {
        float x = contentX;
        float y = contentY;
        float w = contentW;
        float h = contentH;
        float footer = 0f;
        switch (page) {
            case HOME -> {
                if (!SpotifyService.connected()) {
                    drawConnectHero(vg, x, y, w, h);
                    return;
                }
                listTop = y;
                listBottom = y + h;
                float ry = listTop - scroll;
                ry = drawSectionHeader(vg, "Recently played", "REFRESH", x, ry, w);
                ry = drawTrackList(vg, x, ry, w, SpotifyService.recentTracks(),
                        SpotifyService.recentLoading(), "Nothing played yet", true);
                ry += 14f;
                ry = drawSectionHeader(vg, "Your playlists", page == Page.HOME ? "REFRESH" : "", x, ry, w);
                ry = drawPlaylistList(vg, x, ry, w, SpotifyService.playlists(),
                        SpotifyService.playlistsLoading(), SpotifyService.playlistsError());
                maxScroll = Math.max(0f, (ry + scroll) - listBottom + 10f);
                scroll = Math.clamp(scroll, 0f, maxScroll);
            }
            case SEARCH -> {
                if (!drawSearchBar(vg, x, y, w)) return;
                listTop = y + 58f;
                listBottom = y + h;
                drawSearchResults(vg, x, listTop - scroll, w);
                maxScroll = Math.max(0f, searchedContentHeight - (listBottom - listTop));
                scroll = Math.clamp(scroll, 0f, maxScroll);
            }
            case PLAYLISTS -> {
                if (!SpotifyService.connected()) {
                    drawConnectHero(vg, x, y, w, h);
                    return;
                }
                listTop = y;
                listBottom = y + h;
                float ry = drawSectionHeader(vg, "Playlists", "REFRESH", x, listTop - scroll, w);
                ry = drawPlaylistList(vg, x, ry, w, SpotifyService.playlists(),
                        SpotifyService.playlistsLoading(), SpotifyService.playlistsError());
                maxScroll = Math.max(0f, (ry + scroll) - listBottom + 10f);
                scroll = Math.clamp(scroll, 0f, maxScroll);
            }
            case LIKED -> {
                if (!SpotifyService.connected()) {
                    drawConnectHero(vg, x, y, w, h);
                    return;
                }
                listTop = y;
                listBottom = y + h;
                String header = "SAVED · " + SpotifyService.likedTotal();
                float ry = drawSectionHeader(vg, header, "REFRESH", x, listTop - scroll, w);
                ry = drawTrackList(vg, x, ry, w, SpotifyService.likedTracks(),
                        SpotifyService.likedLoading(), "No liked songs yet", true);
                maxScroll = Math.max(0f, (ry + scroll) - listBottom + 10f);
                scroll = Math.clamp(scroll, 0f, maxScroll);
            }
            case LOCAL -> {
                listTop = y;
                listBottom = y + h;
                float ry = drawSectionHeader(vg, "Local library", "RESCAN", x, listTop - scroll, w);
                shownLocal.addAll(MusicPlayer.tracks());
                if (shownLocal.isEmpty()) {
                    GuiKit.icon(vg, MaterialIcon.FOLDER_OPEN, x + w / 2f, listTop + 70f, 28f,
                            WsaTheme.muted(), 110, Alignment.CENTER_MIDDLE);
                    WsaTheme.text(vg, "Drop MP3 or WAV files into llwvm/music",
                            x + w / 2f, listTop + 104f, WsaTheme.muted(), 210, 10.5f, true,
                            Alignment.CENTER_MIDDLE);
                } else {
                    float rowH = 46f;
                    for (int i = 0; i < shownLocal.size(); i++) {
                        MusicPlayer.Track track = shownLocal.get(i);
                        float rowY = ry + i * rowH;
                        if (rowY + rowH < listTop || rowY > listBottom) continue;
                        boolean hover = contains(x, rowY, w, rowH, mouseX, mouseY);
                        if (hover) vg.roundedRectangle(x, rowY, w, rowH - 4f, 14f, Theme.onSurface(14));
                        boolean playing = MusicPlayer.current() == track && MusicPlayer.isPlaying();
                        vg.roundedRectangle(x + 6f, rowY + 5f, 32f, 32f, 10f,
                                WsaTheme.withAlpha(playing ? Theme.primaryContainer() : Theme.surfaceContainerHighest(), 225));
                        GuiKit.icon(vg, playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                                x + 22f, rowY + 21f, 14f,
                                playing ? WsaTheme.accent() : WsaTheme.muted(), 235, Alignment.CENTER_MIDDLE);
                        WsaTheme.text(vg, GuiKit.fit(vg, track.displayName(),
                                        NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.6f, w - 150f),
                                x + 46f, rowY + 14f, WsaTheme.text(), 240, 10.6f, true,
                                Alignment.LEFT_MIDDLE);
                        WsaTheme.text(vg, track.format() + "  ·  " + formatTime(track.durationMs()),
                                x + 46f, rowY + 29f, WsaTheme.muted(), 205, 8.8f, false,
                                Alignment.LEFT_MIDDLE);
                        hits.add(new Hit(x, rowY, w, rowH - 4f, "LOCALPLAY:" + i));
                    }
                    ry += shownLocal.size() * rowH;
                }
                maxScroll = Math.max(0f, (ry + scroll) - listBottom + 10f);
                scroll = Math.clamp(scroll, 0f, maxScroll);
            }
            case DETAIL -> drawDetail(vg, x, y, w, h);
        }
    }

    private void drawConnectHero(NVGU vg, float x, float y, float w, float h) {
        float cardW = Math.min(w, 520f);
        float cardH = Math.min(h - 8f, 230f);
        float cx = x + (w - cardW) / 2f;
        float cy = y + Math.max(0f, (h - cardH) * 0.32f);
        GuiKit.card(vg, cx, cy, cardW, cardH, 22f, Theme.input(), 185, 170);
        vg.circle(cx + cardW / 2f, cy + 46f, 26f, WsaTheme.withAlpha(Theme.primaryContainer(), 220));
        GuiKit.icon(vg, MaterialIcon.MUSIC_NOTE, cx + cardW / 2f, cy + 46f, 24f,
                Theme.onPrimaryContainer(), 240, Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, "Connect Spotify with one click", cx + cardW / 2f, cy + 92f,
                WsaTheme.text(), 245, 14f, true, Alignment.CENTER_MIDDLE);
        String note = SpotifyService.status() == SpotifyService.Status.CONNECTING
                ? "Waiting for your browser login…"
                : "Browse playlists, search songs, like tracks and control playback natively.";
        WsaTheme.text(vg, GuiKit.fit(vg, note, NVGFonts.INTER.getIdentifier(), 9.8f, cardW - 48f),
                cx + cardW / 2f, cy + 114f, WsaTheme.muted(), 220, 9.8f, false,
                Alignment.CENTER_MIDDLE);
        float bw = 152f;
        float bh = 34f;
        float bx = cx + (cardW - bw) / 2f;
        float by = cy + cardH - 62f;
        boolean hover = contains(bx, by, bw, bh, mouseX, mouseY);
        boolean connecting = SpotifyService.status() == SpotifyService.Status.CONNECTING;
        vg.roundedRectangle(bx, by, bw, bh, bh / 2f,
                connecting ? GuiKit.surface(Theme.primary(), 130)
                        : (hover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary()));
        WsaTheme.text(vg, connecting ? "Cancel" : "Connect Spotify", bx + bw / 2f, by + bh / 2f,
                connecting ? Theme.onPrimary(175) : Theme.onAccent(), 245, 9.8f, true,
                Alignment.CENTER_MIDDLE);
        hits.add(new Hit(bx, by, bw, bh, "CONNECT"));
        String error = SpotifyService.errorMessage();
        if (error != null && !error.isBlank()) {
            WsaTheme.text(vg, GuiKit.fit(vg, error, NVGFonts.INTER.getIdentifier(), 9f, cardW - 48f),
                    cx + cardW / 2f, cy + cardH - 18f, WsaTheme.danger(), 220, 9f, false,
                    Alignment.CENTER_MIDDLE);
        }
    }

    private boolean drawSearchBar(NVGU vg, float x, float y, float w) {
        searchX = x;
        searchY = y;
        searchW = w;
        searchH = 44f;
        boolean hover = contains(x, y, w, searchH, mouseX, mouseY);
        vg.roundedRectangle(x, y, w, searchH, searchH / 2f,
                GuiKit.surface(Theme.surfaceContainerHighest(), 190));
        if (searchFocused) {
            vg.roundedRectangleBorder(x, y, w, searchH, searchH / 2f, 1.4f, WsaTheme.accent(), Border.INSIDE);
        } else if (hover) {
            vg.roundedRectangleBorder(x, y, w, searchH, searchH / 2f, 1f, Theme.outlineVariant(200), Border.INSIDE);
        }
        GuiKit.icon(vg, MaterialIcon.SEARCH, x + 22f, y + searchH / 2f, 16f,
                searchFocused ? WsaTheme.accent() : WsaTheme.muted(), 230, Alignment.CENTER_MIDDLE);
        String shown = searchText == null ? "" : searchText;
        String view = shown.isEmpty() ? "Search songs, artists, albums or playlists" : shown;
        if (searchFocused) view += "|";
        WsaTheme.text(vg, GuiKit.fit(vg, view, NVGFonts.INTER.getIdentifier(), 11.2f, w - 82f),
                x + 44f, y + searchH / 2f, shown.isEmpty() ? WsaTheme.muted() : WsaTheme.text(),
                235, 11.2f, false, Alignment.LEFT_MIDDLE);
        hits.add(new Hit(x, y, w, searchH, "SEARCH_FIELD"));
        if (!shown.isEmpty()) {
            float bx = x + w - 34f;
            boolean clearHover = contains(bx - 12f, y + 8f, 36f, 28f, mouseX, mouseY);
            if (clearHover) vg.circle(bx, y + searchH / 2f, 12f, Theme.onSurface(20));
            GuiKit.icon(vg, MaterialIcon.CLOSE, bx, y + searchH / 2f, 13f,
                    clearHover ? WsaTheme.text() : WsaTheme.muted(), 225, Alignment.CENTER_MIDDLE);
            hits.add(new Hit(bx - 14f, y + 6f, 30f, 32f, "SEARCH_CLEAR"));
        }
        return true;
    }

    private float drawSectionHeader(NVGU vg, String title, String action, float x, float y, float w) {
        WsaTheme.label(vg, title.toUpperCase(Locale.ROOT), x + 4f, y + 6f, WsaTheme.accent(), 225);
        if (action != null && !action.isBlank()) {
            float aw = 76f;
            float ax = x + w - aw;
            boolean hover = contains(ax, y, aw, 22f, mouseX, mouseY);
            if (hover) vg.roundedRectangle(ax, y + 1f, aw, 20f, 10f, Theme.primary(20));
            WsaTheme.text(vg, action, ax + aw / 2f, y + 11f, WsaTheme.accent(), 230, 8.7f, true,
                    Alignment.CENTER_MIDDLE);
            hits.add(new Hit(ax, y, aw, 22f, "REFRESH"));
        }
        return y + 28f;
    }

    private float drawPlaylistList(NVGU vg, float x, float y, float w,
                                   List<SpotifyService.Playlist> playlists,
                                   boolean loading, String error) {
        float ry = y;
        if (loading && playlists.isEmpty()) {
            WsaTheme.text(vg, "Loading playlists…", x + 6f, ry + 16f, WsaTheme.muted(), 210, 10f,
                    false, Alignment.LEFT_MIDDLE);
            return ry + 40f;
        }
        if (error != null && !error.isBlank() && playlists.isEmpty()) {
            WsaTheme.text(vg, error, x + 6f, ry + 16f, WsaTheme.danger(), 220, 9.6f, false,
                    Alignment.LEFT_MIDDLE);
            return ry + 40f;
        }
        if (playlists.isEmpty()) {
            WsaTheme.text(vg, "No playlists found", x + 6f, ry + 16f, WsaTheme.muted(), 200, 10f,
                    false, Alignment.LEFT_MIDDLE);
            return ry + 40f;
        }
        float rowH = 54f;
        for (int i = 0; i < playlists.size(); i++) {
            SpotifyService.Playlist playlist = playlists.get(i);
            float rowY = ry + i * rowH;
            if (rowY + rowH < listTop - 2f || rowY > listBottom + 2f) continue;
            int idx = shownPlaylists.size();
            shownPlaylists.add(playlist);
            boolean hover = contains(x, rowY, w, rowH - 4f, mouseX, mouseY);
            if (hover) vg.roundedRectangle(x, rowY, w, rowH - 4f, 14f, Theme.onSurface(14));
            drawCover(vg, playlist.imageUrl(), x + 6f, rowY + 3f, 42f, 12f, MaterialIcon.LIBRARY_MUSIC);
            WsaTheme.text(vg, GuiKit.fit(vg, playlist.name(),
                            NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.8f, w - 130f),
                    x + 58f, rowY + 15f, WsaTheme.text(), 240, 10.8f, true, Alignment.LEFT_MIDDLE);
            String meta = (playlist.owner() == null || playlist.owner().isBlank() ? "Spotify" : playlist.owner())
                    + "  ·  " + playlist.trackCount() + (playlist.trackCount() == 1 ? " track" : " tracks");
            WsaTheme.text(vg, GuiKit.fit(vg, meta, NVGFonts.INTER.getIdentifier(), 9f, w - 130f),
                    x + 58f, rowY + 31f, WsaTheme.muted(), 205, 9f, false, Alignment.LEFT_MIDDLE);
            GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, x + w - 24f, rowY + 25f, 16f,
                    hover ? WsaTheme.accent() : WsaTheme.muted(), hover ? 235 : 140,
                    Alignment.CENTER_MIDDLE);
            hits.add(new Hit(x, rowY, w, rowH - 4f, "PL:" + idx));
        }
        return ry + playlists.size() * rowH;
    }

    private float drawTrackList(NVGU vg, float x, float y, float w,
                                List<SpotifyService.Track> tracks, boolean loading,
                                String emptyText, boolean showLike) {
        float ry = y;
        if (loading && tracks.isEmpty()) {
            WsaTheme.text(vg, "Loading tracks…", x + 6f, ry + 16f, WsaTheme.muted(), 210, 10f,
                    false, Alignment.LEFT_MIDDLE);
            return ry + 40f;
        }
        if (tracks.isEmpty()) {
            WsaTheme.text(vg, emptyText, x + 6f, ry + 16f, WsaTheme.muted(), 200, 10f,
                    false, Alignment.LEFT_MIDDLE);
            return ry + 40f;
        }
        float rowH = 50f;
        boolean wide = w >= 460f;
        for (int i = 0; i < tracks.size(); i++) {
            SpotifyService.Track track = tracks.get(i);
            float rowY = ry + i * rowH;
            if (rowY + rowH < listTop - 2f || rowY > listBottom + 2f) continue;
            int idx = shownTracks.size();
            shownTracks.add(track);
            // Row hit goes first so the icon hits added later are checked before it.
            hits.add(new Hit(x, rowY, w, rowH - 4f, "TPLAY:" + idx));
            boolean hover = contains(x, rowY, w, rowH - 4f, mouseX, mouseY);
            if (hover) vg.roundedRectangle(x, rowY, w, rowH - 4f, 14f, Theme.onSurface(14));
            drawCover(vg, track.imageUrl(), x + 6f, rowY + 3f, 40f, 12f, MaterialIcon.MUSIC_NOTE);
            float right = x + w - 8f;
            if (wide) {
                GuiKit.icon(vg, MaterialIcon.ADD, right - 14f, rowY + 23f, 13f,
                        WsaTheme.muted(), 185, Alignment.CENTER_MIDDLE);
                hits.add(new Hit(right - 30f, rowY + 5f, 28f, 36f, "QUEUE:" + idx));
                right -= 34f;
            }
            if (showLike) {
                boolean liked = SpotifyService.isLiked(track.id());
                GuiKit.icon(vg, MaterialIcon.HEART, right - 14f, rowY + 23f, 14f,
                        liked ? WsaTheme.accent() : WsaTheme.muted(), liked ? 240 : 175,
                        Alignment.CENTER_MIDDLE);
                hits.add(new Hit(right - 30f, rowY + 5f, 28f, 36f, "LIKE:" + idx));
                right -= 36f;
            }
            float durW = 44f;
            WsaTheme.text(vg, formatTime(track.durationMs()), right - 4f, rowY + 23f,
                    WsaTheme.muted(), 195, 8.8f, true, Alignment.RIGHT_MIDDLE);
            right -= durW + 6f;
            float textW = Math.max(40f, right - (x + 56f));
            WsaTheme.text(vg, GuiKit.fit(vg, track.title(),
                            NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.6f, textW),
                    x + 56f, rowY + 15f, WsaTheme.text(), 240, 10.6f, true, Alignment.LEFT_MIDDLE);
            String sub = track.artists() == null || track.artists().isBlank() ? "Spotify" : track.artists();
            WsaTheme.text(vg, GuiKit.fit(vg, sub, NVGFonts.INTER.getIdentifier(), 9f, textW),
                    x + 56f, rowY + 30f, WsaTheme.muted(), 205, 9f, false, Alignment.LEFT_MIDDLE);
        }
        return ry + tracks.size() * rowH;
    }

    private float searchedContentHeight;

    private void drawSearchResults(NVGU vg, float x, float y, float w) {
        String query = searchText == null ? "" : searchText.trim();
        SpotifyService.SearchResults results = SpotifyService.searchResults();
        float ry = y;
        if (query.isEmpty()) {
            WsaTheme.text(vg, "Type to search Spotify", x + w / 2f, listTop + 60f,
                    WsaTheme.muted(), 200, 11f, true, Alignment.CENTER_MIDDLE);
            searchedContentHeight = 0f;
            return;
        }
        if (SpotifyService.searchLoading() && (results == null || !query.equals(results.query()))) {
            WsaTheme.text(vg, "Searching…", x + 6f, ry + 16f, WsaTheme.muted(), 210, 10f,
                    false, Alignment.LEFT_MIDDLE);
            searchedContentHeight = 40f;
            return;
        }
        String error = SpotifyService.searchError();
        if (error != null && !error.isBlank()) {
            WsaTheme.text(vg, error, x + 6f, ry + 16f, WsaTheme.danger(), 220, 9.6f, false,
                    Alignment.LEFT_MIDDLE);
            searchedContentHeight = 40f;
            return;
        }
        if (results == null) {
            searchedContentHeight = 0f;
            return;
        }
        if (!results.tracks().isEmpty()) {
            ry = drawSectionHeader(vg, "Songs", "", x, ry, w);
            ry = drawTrackList(vg, x, ry, w, results.tracks(), false, "No tracks", true);
            ry += 10f;
        }
        if (!results.playlists().isEmpty()) {
            ry = drawSectionHeader(vg, "Playlists", "", x, ry, w);
            ry = drawPlaylistList(vg, x, ry, w, results.playlists(), false, "");
            ry += 10f;
        }
        if (!results.albums().isEmpty()) {
            ry = drawSectionHeader(vg, "Albums", "", x, ry, w);
            float rowH = 50f;
            for (int i = 0; i < results.albums().size(); i++) {
                SpotifyService.Album album = results.albums().get(i);
                float rowY = ry + i * rowH;
                if (rowY + rowH < listTop - 2f || rowY > listBottom + 2f) continue;
                int idx = shownAlbums.size();
                shownAlbums.add(album);
                boolean hover = contains(x, rowY, w, rowH - 4f, mouseX, mouseY);
                if (hover) vg.roundedRectangle(x, rowY, w, rowH - 4f, 14f, Theme.onSurface(14));
                drawCover(vg, album.imageUrl(), x + 6f, rowY + 3f, 40f, 12f, MaterialIcon.MUSIC_NOTE);
                WsaTheme.text(vg, GuiKit.fit(vg, album.name(),
                                NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.6f, w - 96f),
                        x + 56f, rowY + 15f, WsaTheme.text(), 240, 10.6f, true, Alignment.LEFT_MIDDLE);
                WsaTheme.text(vg, GuiKit.fit(vg, (album.artists() == null || album.artists().isBlank()
                                ? "Album" : album.artists()) + (album.releaseDate() == null
                                || album.releaseDate().isBlank() ? "" : "  ·  " + album.releaseDate()),
                                NVGFonts.INTER.getIdentifier(), 9f, w - 96f),
                        x + 56f, rowY + 30f, WsaTheme.muted(), 205, 9f, false, Alignment.LEFT_MIDDLE);
                hits.add(new Hit(x, rowY, w, rowH - 4f, "ALBUM:" + idx));
            }
            ry += results.albums().size() * rowH + 10f;
        }
        if (!results.artists().isEmpty()) {
            ry = drawSectionHeader(vg, "Artists", "", x, ry, w);
            float rowH = 50f;
            for (int i = 0; i < results.artists().size(); i++) {
                SpotifyService.Artist artist = results.artists().get(i);
                float rowY = ry + i * rowH;
                if (rowY + rowH < listTop - 2f || rowY > listBottom + 2f) continue;
                int idx = shownArtists.size();
                shownArtists.add(artist);
                boolean hover = contains(x, rowY, w, rowH - 4f, mouseX, mouseY);
                if (hover) vg.roundedRectangle(x, rowY, w, rowH - 4f, 14f, Theme.onSurface(14));
                drawCover(vg, artist.imageUrl(), x + 6f, rowY + 3f, 40f, 20f, MaterialIcon.PERSON);
                WsaTheme.text(vg, GuiKit.fit(vg, artist.name(),
                                NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.6f, w - 96f),
                        x + 56f, rowY + 22f, WsaTheme.text(), 240, 10.6f, true, Alignment.LEFT_MIDDLE);
                hits.add(new Hit(x, rowY, w, rowH - 4f, "ARTIST:" + idx));
            }
            ry += results.artists().size() * rowH;
        }
        if (results.tracks().isEmpty() && results.playlists().isEmpty()
                && results.albums().isEmpty() && results.artists().isEmpty()) {
            WsaTheme.text(vg, "No results for \"" + query + "\"", x + w / 2f, listTop + 70f,
                    WsaTheme.muted(), 210, 10.6f, true, Alignment.CENTER_MIDDLE);
        }
        searchedContentHeight = (ry + scroll) - listTop;
    }

    private void drawDetail(NVGU vg, float x, float y, float w, float h) {
        SpotifyService.Detail detail = SpotifyService.detail();
        listTop = y;
        listBottom = y + h;
        float ry = listTop - scroll;
        boolean hoverBack = contains(x, ry, 78f, 26f, mouseX, mouseY);
        if (hoverBack) vg.roundedRectangle(x, ry, 78f, 26f, 13f, Theme.onSurface(16));
        GuiKit.icon(vg, MaterialIcon.LEFT_ARROW, x + 15f, ry + 13f, 13f,
                hoverBack ? WsaTheme.text() : WsaTheme.muted(), 230, Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, "Back", x + 28f, ry + 13f, hoverBack ? WsaTheme.text() : WsaTheme.muted(),
                225, 9.2f, true, Alignment.LEFT_MIDDLE);
        hits.add(new Hit(x, ry, 78f, 26f, "BACK"));
        ry += 38f;
        if (detail == null || (SpotifyService.detailLoading() && detail.tracks().isEmpty())) {
            WsaTheme.text(vg, "Loading…", x + 6f, ry + 20f, WsaTheme.muted(), 210, 10.5f,
                    false, Alignment.LEFT_MIDDLE);
            maxScroll = 0f;
            return;
        }
        String error = SpotifyService.detailError();
        if (error != null && !error.isBlank() && detail.tracks().isEmpty()) {
            WsaTheme.text(vg, error, x + 6f, ry + 20f, WsaTheme.danger(), 220, 9.8f, false,
                    Alignment.LEFT_MIDDLE);
        }
        float cover = 84f;
        drawCover(vg, detail.imageUrl(), x + 4f, ry, cover, 18f,
                "artist".equals(detail.kind()) ? MaterialIcon.PERSON : MaterialIcon.MUSIC_NOTE);
        float tx = x + 104f;
        float tw = Math.max(80f, w - 110f);
        WsaTheme.text(vg, GuiKit.fit(vg, detail.title(),
                        NVGFonts.INTER_BOLD.getIdentifier(), 16f, tw),
                tx, ry + 18f, WsaTheme.text(), 248, 16f, true, Alignment.LEFT_MIDDLE);
        String subtitle = detail.subtitle() == null ? "" : detail.subtitle();
        if (subtitle.isBlank())
            subtitle = detail.tracks().size() + (detail.tracks().size() == 1 ? " track" : " tracks");
        WsaTheme.text(vg, GuiKit.fit(vg, subtitle, NVGFonts.INTER.getIdentifier(), 9.8f, tw),
                tx, ry + 39f, WsaTheme.muted(), 215, 9.8f, false, Alignment.LEFT_MIDDLE);
        float playW = 104f;
        float playH = 28f;
        float playX = tx;
        float playY = ry + 54f;
        boolean playHover = contains(playX, playY, playW, playH, mouseX, mouseY);
        vg.roundedRectangle(playX, playY, playW, playH, playH / 2f,
                playHover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary());
        GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, playX + 20f, playY + playH / 2f, 14f,
                Theme.onAccent(), 245, Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, "Play all", playX + 34f, playY + playH / 2f, Theme.onAccent(),
                245, 9.2f, true, Alignment.LEFT_MIDDLE);
        hits.add(new Hit(playX, playY, playW, playH, "PLAY_ALL"));
        ry += cover + 14f;
        if (SpotifyService.detailLoading() && !detail.tracks().isEmpty()) {
            WsaTheme.text(vg, "Loading…", x + 6f, ry, WsaTheme.muted(), 200, 9f, false,
                    Alignment.LEFT_MIDDLE);
            ry += 16f;
        }
        ry = drawTrackList(vg, x, ry, w, detail.tracks(), false, "No tracks", true);
        maxScroll = Math.max(0f, (ry + scroll) - listBottom + 10f);
        scroll = Math.clamp(scroll, 0f, maxScroll);
    }

    private void drawCover(NVGU vg, String url, float x, float y, float size, float radius, String fallbackIcon) {
        String tex = ensureTexture(vg, url);
        boolean drawn = false;
        if (tex != null) {
            try {
                vg.texturedRoundedRectangle(x, y, size, size, radius, tex);
                drawn = true;
            } catch (Exception ignored) {
            }
        }
        if (!drawn) {
            vg.roundedRectangle(x, y, size, size, radius, Theme.surfaceContainerHighest(225));
            GuiKit.icon(vg, fallbackIcon, x + size / 2f, y + size / 2f, size * 0.4f,
                    WsaTheme.muted(), 220, Alignment.CENTER_MIDDLE);
        }
        vg.roundedRectangleBorder(x, y, size, size, radius, 1f, Theme.outlineVariant(100), Border.INSIDE);
    }

    private String ensureTexture(NVGU vg, String url) {
        if (url == null || url.isBlank()) return null;
        String cached = texCache.get(url);
        if (cached != null && vg.hasTexture(cached)) return cached;
        byte[] bytes = SpotifyService.imageBytes(url);
        if (bytes == null || bytes.length == 0) return null;
        String key = "llwvm-art-" + Integer.toHexString(url.hashCode());
        if (!vg.hasTexture(key)) {
            try {
                vg.createTexture(key, new ByteArrayInputStream(bytes));
            } catch (Exception ignored) {
                return null;
            }
        }
        if (vg.hasTexture(key)) {
            texCache.put(url, key);
            return key;
        }
        return null;
    }

    private String ensureActiveArtTexture(NVGU vg) {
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
        String key = artTexture;
        if (key.isBlank()) return null;
        if (vg.hasTexture(key)) return key;
        try {
            vg.createTexture(key, new ByteArrayInputStream(bytes));
        } catch (Exception ignored) {
            return null;
        }
        return vg.hasTexture(key) ? key : null;
    }

    private void drawNowPlayingBar(NVGU vg) {
        float x = barX;
        float y = barY;
        float w = barW;
        float h = barH;
        GuiKit.card(vg, x, y, w, h, 20f, Theme.input(), 185, 170);
        boolean hasTrack = MusicPlayer.activeTitle() != null && !MusicPlayer.activeTitle().isBlank();
        boolean playing = MusicPlayer.activePlaying();
        boolean spotify = MusicPlayer.controlsSpotify();
        MusicPlayer.ensureActiveLyrics();
        float art = h - 30f;
        if (art > 76f) art = 76f;
        float artX = x + 14f;
        float artY = y + 13f;
        boolean artDrawn = false;
        String artTex = ensureActiveArtTexture(vg);
        if (artTex != null) {
            try {
                vg.texturedRoundedRectangle(artX, artY, art, art, 14f, artTex);
                artDrawn = true;
            } catch (Exception ignored) {
            }
        }
        if (!artDrawn) {
            vg.roundedRectangle(artX, artY, art, art, 14f,
                    hasTrack ? Theme.primaryContainer(230) : Theme.surfaceContainerHighest(230));
            GuiKit.icon(vg, hasTrack && playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                    artX + art / 2f, artY + art / 2f, art * 0.42f,
                    hasTrack ? Theme.onPrimaryContainer() : WsaTheme.muted(), 235,
                    Alignment.CENTER_MIDDLE);
        }
        vg.roundedRectangleBorder(artX, artY, art, art, 14f, 1f, Theme.outlineVariant(110), Border.INSIDE);

        float textX = artX + art + 12f;
        boolean roomForRight = w >= 640f;
        float controlsCx = x + w * 0.5f;
        float titleMax = Math.max(80f, (roomForRight ? (x + w - 190f) : (x + w - 16f)) - textX);
        if (controlsCx - 130f < textX + titleMax + 10f) titleMax = Math.max(60f, controlsCx - 135f - textX);
        String title = hasTrack ? MusicPlayer.activeTitle() : "Nothing playing";
        String artist = hasTrack ? MusicPlayer.activeArtist() : "";
        long duration = hasTrack ? MusicPlayer.activeDurationMs() : 0L;
        long pos = hasTrack ? MusicPlayer.activePositionMs() : 0L;
        WsaTheme.text(vg, GuiKit.fit(vg, title, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.2f, titleMax),
                textX, y + 18f, hasTrack ? WsaTheme.text() : WsaTheme.muted(), 245, 11.2f, true,
                Alignment.LEFT_MIDDLE);
        String sub = (artist == null || artist.isBlank() ? (spotify ? "Spotify" : "") : artist)
                + (hasTrack ? "  ·  " + formatTime(pos) + " / " + formatTime(duration) : "");
        WsaTheme.text(vg, GuiKit.fit(vg, sub, NVGFonts.INTER.getIdentifier(), 8.9f, titleMax),
                textX, y + 33f, WsaTheme.muted(), 210, 8.9f, false, Alignment.LEFT_MIDDLE);

        float cy = y + 32f;
        float shuffleX = controlsCx - 112f;
        boolean shuffleOn = MusicPlayer.activeShuffle();
        String repeatState = MusicPlayer.activeRepeatState();
        boolean repeatOn = !"off".equals(repeatState);
        String repeatGlyph = "track".equals(repeatState)
                ? MaterialIcon.REPEAT_ONE : MaterialIcon.REPEAT;
        boolean noTracks = !hasTrack && !SpotifyService.connected();
        barButton(vg, shuffleX, cy, 28f, MaterialIcon.SHUFFLE, false, shuffleOn, "SHUFFLE", noTracks);
        barButton(vg, controlsCx - 58f, cy, 32f, MaterialIcon.SKIP_PREVIOUS, false, false, "PREV", noTracks);
        barButton(vg, controlsCx, cy, 42f, playing ? MaterialIcon.PAUSE : MaterialIcon.PLAY_ARROW,
                true, false, "PLAY", noTracks);
        barButton(vg, controlsCx + 58f, cy, 32f, MaterialIcon.SKIP_NEXT, false, false, "NEXT", noTracks);
        barButton(vg, shuffleX + 224f, cy, 28f, repeatGlyph, false, repeatOn, "REPEAT", noTracks);

        if (roomForRight) {
            float rx = x + w - 14f;
            boolean lyricsHover = contains(rx - 74f, y + 12f, 74f, 26f, mouseX, mouseY);
            vg.roundedRectangle(rx - 74f, y + 12f, 74f, 26f, 13f,
                    lyricsOpen ? Theme.secondaryContainer(230)
                            : (lyricsHover ? Theme.onSurface(18) : Theme.surfaceContainerHighest(170)));
            WsaTheme.text(vg, "Lyrics", rx - 37f, y + 25f,
                    lyricsOpen ? Theme.onSecondaryContainer() : WsaTheme.muted(), 235, 9f, true,
                    Alignment.CENTER_MIDDLE);
            hits.add(new Hit(rx - 74f, y + 12f, 74f, 26f, "LYRICS"));
            float vwMax = 86f;
            float vx = rx - 74f - 12f - vwMax - 22f;
            if (vx > controlsCx + 130f) {
                float vol = draggingVolume && lastVolume >= 0f ? lastVolume
                        : MusicPlayer.activeVolume();
                vol = Math.clamp(vol, 0f, 1f);
                volX = vx;
                volW = vwMax;
                GuiKit.icon(vg, vol <= 0.001f ? MaterialIcon.VOLUME_OFF : MaterialIcon.VOLUME_UP,
                        vx - 12f, y + 25f, 14f, WsaTheme.muted(), 225, Alignment.CENTER_MIDDLE);
                boolean volHover = contains(vx - 8f, y + 13f, vwMax + 16f, 26f, mouseX, mouseY);
                vg.roundedRectangle(vx, y + 23.5f, vwMax, 4f, 2f,
                        GuiKit.surface(Theme.surfaceContainerHighest(), 190));
                if (vol > 0f)
                    vg.roundedRectangle(vx, y + 23.5f, Math.max(4f, vwMax * vol), 4f, 2f, WsaTheme.accent());
                vg.circle(vx + vwMax * vol, y + 25.5f, volHover || draggingVolume ? 6f : 4.8f, WsaTheme.accent());
                hits.add(new Hit(vx - 8f, y + 12f, vwMax + 16f, 28f, "VOLUME"));
            }
        }

        float px = x + 14f;
        float pw = Math.max(20f, w - 28f);
        float py = y + h - 16f;
        float ratio;
        if (draggingSeek && lastSeekRatio >= 0f) ratio = lastSeekRatio;
        else ratio = duration > 0L ? (float) pos / (float) duration : 0f;
        ratio = Math.clamp(ratio, 0f, 1f);
        this.seekX = px;
        this.seekW = pw;
        boolean seekHover = contains(px - 6f, py - 10f, pw + 12f, 20f, mouseX, mouseY);
        vg.roundedRectangle(px, py, pw, 4f, 2f, GuiKit.surface(Theme.surfaceContainerHighest(), 190));
        if (ratio > 0f)
            vg.roundedRectangle(px, py, Math.max(4f, pw * ratio), 4f, 2f, WsaTheme.accent());
        vg.circle(px + pw * ratio, py + 2f, seekHover || draggingSeek ? 6f : 4.6f, WsaTheme.accent());
        hits.add(new Hit(px - 6f, py - 10f, pw + 12f, 20f, "SEEK"));

        if (lyricsOpen && contentW >= 520f) drawLyricsPanel(vg, contentX + contentW - 288f,
                contentY, 288f, contentH, pos);
    }

    private void barButton(NVGU vg, float cx, float cy, float size, String glyph,
                           boolean primary, boolean active, String id, boolean disabled) {
        boolean hover = !disabled && contains(cx - size / 2f, cy - size / 2f, size, size, mouseX, mouseY);
        float r = size / 2f;
        Color bg;
        Color fg;
        if (primary) {
            bg = disabled ? GuiKit.surface(Theme.outlineVariant(), 180)
                    : (hover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary());
            fg = disabled ? WsaTheme.muted() : Theme.onAccent();
        } else {
            bg = hover ? Theme.onSurface(20)
                    : (active ? Theme.secondaryContainer(220) : WsaTheme.withAlpha(Theme.surfaceContainerHighest(), 0));
            fg = active ? Theme.onSecondaryContainer() : (hover ? WsaTheme.text() : WsaTheme.muted());
        }
        if (bg.getAlpha() > 0) vg.circle(cx, cy, r, bg);
        GuiKit.icon(vg, glyph, cx, cy, primary ? size * 0.5f : size * 0.56f, fg,
                disabled ? 140 : 235, Alignment.CENTER_MIDDLE);
        hits.add(new Hit(cx - size / 2f, cy - size / 2f, size, size, id));
    }

    private void drawLyricsPanel(NVGU vg, float x, float y, float w, float h, long posMs) {
        if (w < 160f || h < 100f) return;
        hits.add(new Hit(x, y, w, h, "NOOP"));
        GuiKit.card(vg, x, y, w, h, 18f, Theme.input(), 195, 170);
        WsaTheme.label(vg, "LYRICS", x + 14f, y + 12f, WsaTheme.accent(), 225);
        LyricsService.Lyrics lyrics = LyricsService.current();
        float top = y + 36f;
        float viewH = h - 46f;
        if (lyrics == null) {
            String note = LyricsService.loading() ? "Loading lyrics…" : "No synced lyrics found";
            WsaTheme.text(vg, note, x + w / 2f, top + viewH / 2f, WsaTheme.muted(), 205, 9.6f,
                    false, Alignment.CENTER_MIDDLE);
            return;
        }
        List<LyricsService.Line> lines = lyrics.lines();
        if (lines.isEmpty()) return;
        int current;
        if (lyrics.synced()) {
            int at = lyrics.indexAt(posMs);
            current = at < 0 ? 0 : Math.min(at, lines.size() - 1);
        } else {
            long duration = MusicPlayer.activeDurationMs();
            float progress = duration > 0L ? Math.clamp((float) posMs / duration, 0f, 1f) : 0f;
            current = Math.min(lines.size() - 1,
                    Math.max(0, (int) Math.floor(progress * lines.size()) - 1));
        }
        final int cur = current;
        vg.scissor(x + 4f, top, w - 8f, viewH, () -> {
            float lineH = 24f;
            float mid = top + viewH * 0.42f;
            int range = Math.max(1, (int) (viewH / lineH / 2f));
            for (int off = -range; off <= range; off++) {
                int idx = cur + off;
                if (idx < 0 || idx >= lines.size()) continue;
                String text = lines.get(idx).text();
                float ly = mid + off * lineH;
                if (off == 0) {
                    WsaTheme.text(vg, GuiKit.fit(vg, text, NVGFonts.INTER_SEMIBOLD.getIdentifier(),
                                    10.4f, w - 28f), x + w / 2f, ly, WsaTheme.accent(), 248,
                            10.4f, true, Alignment.CENTER_MIDDLE);
                } else {
                    WsaTheme.text(vg, GuiKit.fit(vg, text, NVGFonts.INTER.getIdentifier(),
                                    9.2f, w - 28f), x + w / 2f, ly, WsaTheme.muted(),
                            Math.abs(off) == 1 ? 175 : 125, 9.2f, false, Alignment.CENTER_MIDDLE);
                }
            }
        });
    }

    // ------------------------------------------------------------------ input
    private static boolean contains(float x, float y, float w, float h, float mx, float my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void handleHit(String id, float mx, float my) {
        if (id == null) return;
        if (id.startsWith("NAV:")) {
            try {
                Page next = Page.valueOf(id.substring(4));
                if (next == Page.SEARCH && page == Page.SEARCH) setSearchFocused(true);
                setPage(next);
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.equals("CLOSE")) {
            closeToPrevious();
            return;
        }
        if (id.equals("CONNECT")) {
            SpotifyService.Status st = SpotifyService.status();
            if (st == SpotifyService.Status.CONNECTED || st == SpotifyService.Status.CONNECTING) {
                SpotifyService.disconnect();
            } else {
                SpotifyService.connect();
            }
            return;
        }
        if (id.equals("SEARCH_FIELD")) {
            setSearchFocused(true);
            return;
        }
        if (id.equals("SEARCH_CLEAR")) {
            searchText = "";
            searchDueAt = 0L;
            SpotifyService.clearSearch();
            setSearchFocused(true);
            return;
        }
        if (id.equals("BACK")) {
            setPage(detailReturn);
            SpotifyService.clearDetail();
            return;
        }
        if (id.equals("REFRESH")) {
            if (page == Page.DETAIL && SpotifyService.detail() != null) {
                SpotifyService.Detail d = SpotifyService.detail();
                switch (d.kind()) {
                    case "album" -> SpotifyService.openAlbum(d.id());
                    case "artist" -> SpotifyService.openArtist(d.id());
                    default -> SpotifyService.openPlaylist(d.id());
                }
            } else {
                SpotifyService.refreshLibrary();
            }
            return;
        }
        if (id.equals("PLAY_ALL")) {
            List<SpotifyService.Track> source = new ArrayList<>();
            if (page == Page.DETAIL && SpotifyService.detail() != null)
                source.addAll(SpotifyService.detail().tracks());
            else
                source.addAll(shownTracks);
            playTrackList(source, 0);
            return;
        }
        if (id.equals("PLAY")) {
            MusicPlayer.toggleActive();
            return;
        }
        if (id.equals("PREV")) {
            MusicPlayer.previousActive();
            return;
        }
        if (id.equals("NEXT")) {
            MusicPlayer.nextActive();
            return;
        }
        if (id.equals("SHUFFLE")) {
            MusicPlayer.toggleShuffleActive();
            return;
        }
        if (id.equals("REPEAT")) {
            MusicPlayer.cycleRepeatActive();
            return;
        }
        if (id.equals("DEVICE")) {
            SpotifyService.cycleDevice();
            return;
        }
        if (id.equals("LYRICS")) {
            lyricsOpen = !lyricsOpen;
            return;
        }
        if (id.equals("SEEK")) {
            draggingSeek = true;
            lastSeekRatio = seekW > 0f ? Math.clamp((mx - seekX) / seekW, 0f, 1f) : 0f;
            return;
        }
        if (id.equals("VOLUME")) {
            draggingVolume = true;
            lastVolume = volW > 0f ? Math.clamp((mx - volX) / volW, 0f, 1f) : 0f;
            return;
        }
        if (id.equals("RESCAN")) {
            MusicPlayer.rescan();
            return;
        }
        if (id.startsWith("TPLAY:")) {
            try {
                playTrackList(new ArrayList<>(shownTracks), Integer.parseInt(id.substring(6)));
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.startsWith("LIKE:")) {
            try {
                SpotifyService.Track track = shownTracks.get(Integer.parseInt(id.substring(5)));
                SpotifyService.toggleLiked(track.id());
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.startsWith("QUEUE:")) {
            try {
                SpotifyService.Track track = shownTracks.get(Integer.parseInt(id.substring(6)));
                SpotifyService.addToQueue(track.uri());
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.startsWith("PL:")) {
            try {
                SpotifyService.Playlist playlist = shownPlaylists.get(Integer.parseInt(id.substring(3)));
                detailReturn = page == Page.DETAIL ? detailReturn : page;
                page = Page.DETAIL;
                scroll = 0f;
                SpotifyService.openPlaylist(playlist.id());
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.startsWith("ALBUM:")) {
            try {
                SpotifyService.Album album = shownAlbums.get(Integer.parseInt(id.substring(6)));
                detailReturn = page == Page.DETAIL ? detailReturn : page;
                page = Page.DETAIL;
                scroll = 0f;
                SpotifyService.openAlbum(album.id());
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.startsWith("ARTIST:")) {
            try {
                SpotifyService.Artist artist = shownArtists.get(Integer.parseInt(id.substring(7)));
                detailReturn = page == Page.DETAIL ? detailReturn : page;
                page = Page.DETAIL;
                scroll = 0f;
                SpotifyService.openArtist(artist.id());
            } catch (Exception ignored) {
            }
            return;
        }
        if (id.startsWith("LOCALPLAY:")) {
            try {
                MusicPlayer.playIndex(Integer.parseInt(id.substring(10)));
            } catch (Exception ignored) {
            }
        }
    }

    private void playTrackList(List<SpotifyService.Track> tracks, int startIndex) {
        if (tracks == null || tracks.isEmpty()) return;
        List<String> uris = new ArrayList<>();
        for (SpotifyService.Track track : tracks) {
            if (track.uri() != null && !track.uri().isBlank()) uris.add(track.uri());
        }
        if (uris.isEmpty()) return;
        MusicPlayer.useSpotifySource();
        SpotifyService.playUris(uris, Math.clamp(startIndex, 0, uris.size() - 1), null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        mouseX = mx;
        mouseY = my;
        if (event.button() != 0) return true;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!contains(hit.x(), hit.y(), hit.w(), hit.h(), mx, my)) continue;
            handleHit(hit.id(), mx, my);
            return true;
        }
        if (page == Page.SEARCH && searchFocused
                && !contains(searchX, searchY, searchW, searchH, mx, my)) {
            setSearchFocused(false);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        mouseX = mx;
        mouseY = my;
        if (draggingSeek) {
            lastSeekRatio = seekW > 0f ? Math.clamp((mx - seekX) / seekW, 0f, 1f) : 0f;
            return true;
        }
        if (draggingVolume) {
            lastVolume = volW > 0f ? Math.clamp((mx - volX) / volW, 0f, 1f) : 0f;
            MusicPlayer.previewActiveVolume(lastVolume);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingSeek) {
            draggingSeek = false;
            if (lastSeekRatio >= 0f) {
                long duration = MusicPlayer.activeDurationMs();
                if (duration > 0L)
                    MusicPlayer.seekActiveMs(Math.round(duration * lastSeekRatio));
            }
            lastSeekRatio = -1f;
        }
        if (draggingVolume) {
            draggingVolume = false;
            if (lastVolume >= 0f)
                MusicPlayer.commitActiveVolume(lastVolume);
            lastVolume = -1f;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        float mx = NanoVGManager.toScaledMouseX(mouseX);
        float my = NanoVGManager.toScaledMouseY(mouseY);
        if (contains(contentX, contentY, contentW, contentH, mx, my)) {
            scroll = Math.clamp(scroll - (float) verticalAmount * 46f, 0f, maxScroll);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (searchFocused) {
                setSearchFocused(false);
            } else {
                closeToPrevious();
            }
            return true;
        }
        if (searchFocused && page == Page.SEARCH) {
            if (event.key() == InputConstants.KEY_BACKSPACE) {
                if (!searchText.isEmpty()) {
                    searchText = searchText.substring(0, searchText.length() - 1);
                    searchDueAt = System.currentTimeMillis() + 280L;
                }
                return true;
            }
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                searchDueAt = 0L;
                SpotifyService.search(searchText);
                return true;
            }
            if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0 && minecraft != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) {
                    clip = clip.replaceAll("[\\r\\n]+", " ").trim();
                    if (searchText.length() + clip.length() > 80)
                        clip = clip.substring(0, Math.max(0, 80 - searchText.length()));
                    searchText += clip;
                    searchDueAt = System.currentTimeMillis() + 280L;
                }
                return true;
            }
            return true;
        }
        if (event.key() == InputConstants.KEY_SPACE) {
            MusicPlayer.toggleActive();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        int cp = event.codepoint();
        if (searchFocused && page == Page.SEARCH && cp >= 32 && cp != 127 && searchText.length() < 80) {
            searchText += new String(Character.toChars(cp));
            searchDueAt = System.currentTimeMillis() + 280L;
            return true;
        }
        return false;
    }

    private static String formatTime(long ms) {
        long total = Math.max(0L, ms) / 1000L;
        long minutes = total / 60L;
        long seconds = total % 60L;
        return (minutes < 10 ? "0" : "") + minutes + ":" + (seconds < 10 ? "0" : "") + seconds;
    }
}
