package dev.uf.plus;

import static dev.uf.plus.SeGui.*;

import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Floating "Music player" window in the SpaceEngine style: title bar (drag to move, X to close), status line, seek bar, transport buttons,
 * volume, alphabetical track list, "Add track" / "Open folder". Hosted by SeGui (next to the menu, like in SE) or by PlayerScreen.
 * One shared instance (Music.win) so the position survives between screens.
 */
final class MusicWindow {
    boolean visible;
    private int x = -1, y = 8, w, h, scroll, mode;      // mode: 1 moving, 2 seeking, 3 volume
    private int grabX, grabY;
    private double seekPrev;

    private static final int ROW = 12;

    void open() { Music.scan(); visible = true; }

    private void fit(int sw, int sh) {
        w = Math.min(340, sw - 16); h = Math.min(sh - 16, 340);
        if (x < 0) x = sw - w - 8;
        x = Math.max(0, Math.min(sw - w, x));
        y = Math.max(0, Math.min(sh - h, y));
    }

    private static int sw() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
    private static int sh() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }

    boolean inside(int mx, int my) { return visible && mx >= x && mx < x + w && my >= y && my < y + h; }

    // ---- geometry (all relative to x / y)
    private int seekX() { return x + 40; }
    private int seekW() { return w - 80; }
    private int volX() { return x + w - 90; }
    private int volW() { return 82; }
    private int listY() { return y + 78; }
    private int listH() { return h - 78 - 26; }
    private int rowsVisible() { return Math.max(1, listH() / ROW); }
    private int btnX(int i) { return x + 6 + i * 24 + (i >= 4 ? 8 : 0); }

    private static String time(long frames) {
        long s = Music.rate > 0 ? frames / Music.rate : 0;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------------------------------------ drawing
    private static void icon(GuiGraphics g, int kind, int cx, int cy, int col) {
        switch (kind) {
            case 0 -> { g.fill(cx - 5, cy - 4, cx - 3, cy + 5, col); for (int c = 0; c < 5; c++) g.fill(cx - 2 + c, cy - c, cx - 1 + c, cy + c + 1, col); }
            case 1 -> { for (int c = 0; c < 6; c++) g.fill(cx - 3 + c, cy - (5 - c), cx - 2 + c, cy + (5 - c) + 1, col); }
            case 2 -> { g.fill(cx - 4, cy - 5, cx - 1, cy + 6, col); g.fill(cx + 1, cy - 5, cx + 4, cy + 6, col); }
            case 3 -> g.fill(cx - 4, cy - 4, cx + 5, cy + 5, col);
            case 4 -> { for (int c = 0; c < 5; c++) g.fill(cx - 4 + c, cy - (4 - c), cx - 3 + c, cy + (4 - c) + 1, col); g.fill(cx + 3, cy - 4, cx + 5, cy + 5, col); }
            default -> { }
        }
    }

    void render(GuiGraphics g, int mx, int my) {
        if (!visible) return;
        Font f = Minecraft.getInstance().font;
        fit(sw(), sh());
        List<Music.Track> tr = Music.tracks;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);

        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER);
        g.fill(x, y, x + w, y + h, 0xB80B0E1C);

        // title bar
        g.fill(x, y, x + w, y + 15, 0xFF161838);
        g.hLine(x, x + w - 1, y + 15, 0xFF7C78C8);
        g.drawString(f, S("music.title", "Music player").getString(), x + 6, y + 4, 0xFFFFFFFF);
        boolean hx = mx >= x + w - 14 && mx < x + w - 3 && my >= y + 3 && my < y + 13;
        g.fill(x + w - 14, y + 3, x + w - 3, y + 13, hx ? 0xFFFFFFFF : BORDER);
        g.fill(x + w - 13, y + 4, x + w - 4, y + 12, 0xFF101230);
        g.drawString(f, "x", x + w - 10, y + 4, hx ? 0xFFFFFFFF : TXT);

        // status line
        String st;
        if (Music.msg != null && !Music.msg.isEmpty() && System.currentTimeMillis() - Music.msgT < 6000) st = Music.msg;
        else {
            int ci = Music.playing ? Music.cur : Music.sel;
            String name = ci >= 0 && ci < tr.size() ? tr.get(ci).name() : "";
            String state = Music.playing ? (Music.paused ? S("music.paused", "Paused") : S("music.playing", "Playing")).getString() : S("music.stopped", "Stopped").getString();
            st = "[" + state + "] " + name;
        }
        g.drawString(f, f.plainSubstrByWidth(st, w - 12), x + 6, y + 21, TXT);

        // seek bar
        long len = Music.len, pos = Music.playing ? Music.curPos : 0;
        double frac = mode == 2 ? seekPrev : len > 0 ? Math.min(1.0, pos / (double) len) : 0;
        g.drawString(f, time(mode == 2 ? (long) (seekPrev * len) : pos), x + 4, y + 35, TXT);
        String tl = time(len);
        g.drawString(f, tl, x + w - 4 - f.width(tl), y + 35, TXT);
        box(g, seekX(), y + 34, seekW(), 10, mode == 2 ? 0xFFFFFFFF : BORDER, TRACK);
        g.fill(seekX() + 2, y + 36, seekX() + 2 + (int) ((seekW() - 4) * frac), y + 42, FILL);
        int kx = seekX() + 1 + (int) ((seekW() - 8) * frac);
        g.fill(kx, y + 33, kx + 6, y + 45, 0xFFD0CEF8);

        // transport buttons: prev, play/pause, stop, next | repeat, shuffle
        for (int i = 0; i < 6; i++) {
            int bx = btnX(i), by = y + 50;
            boolean hv = mx >= bx && mx < bx + 22 && my >= by && my < by + 16;
            boolean on = i == 4 ? UfPlus.musicRepeat : i == 5 && UfPlus.musicShuffle;
            box(g, bx, by, 22, 16, hv ? 0xFFFFFFFF : BORDER, on ? 0xFF3B3A8A : hv ? 0xFF2A2C60 : 0xFF1C1E44);
            int cx = bx + 11, cy = by + 8;
            if (i == 0) icon(g, 0, cx, cy, TXT);
            else if (i == 1) icon(g, Music.playing && !Music.paused ? 2 : 1, cx, cy, TXT);
            else if (i == 2) icon(g, 3, cx, cy, TXT);
            else if (i == 3) icon(g, 4, cx, cy, TXT);
            else { String s = i == 4 ? "R" : "S"; g.drawString(f, s, cx - f.width(s) / 2, cy - 4, on ? 0xFFFFFFFF : TXT); }
        }

        // volume
        String vt = S("music.volume", "Volume").getString() + " " + UfPlus.musicVol;
        g.drawString(f, vt, volX(), y + 50, TXT);
        box(g, volX(), y + 61, volW(), 10, mode == 3 ? 0xFFFFFFFF : BORDER, TRACK);
        g.fill(volX() + 2, y + 63, volX() + 2 + (int) ((volW() - 4) * Math.max(0, Math.min(100, UfPlus.musicVol)) / 100.0), y + 69, FILL);

        // list
        int ly = listY(), lh = listH(), vis = rowsVisible();
        box(g, x + 6, ly - 2, w - 12, lh + 4, BORDER, 0xFF0E1024);
        int maxScroll = Math.max(0, tr.size() - vis);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        g.enableScissor(x + 7, ly - 1, x + w - 7, ly + lh + 1);
        for (int i = 0; i < vis + 1 && scroll + i < tr.size(); i++) {
            int idx = scroll + i, ry = ly + i * ROW;
            boolean isSel = idx == Music.sel, isCur = Music.playing && idx == Music.cur;
            boolean hv = mx >= x + 7 && mx < x + w - 12 && my >= ry && my < ry + ROW && my < ly + lh;
            if (isSel) g.fill(x + 7, ry, x + w - 7, ry + ROW, 0xFF5B58B8);
            else if (hv) g.fill(x + 7, ry, x + w - 7, ry + ROW, 0x40FFFFFF);
            else if (idx % 2 == 1) g.fill(x + 7, ry, x + w - 7, ry + ROW, 0x25FFFFFF);
            g.drawString(f, f.plainSubstrByWidth(tr.get(idx).name(), w - 30), x + 10, ry + 2, isSel ? 0xFFFFFFFF : isCur ? ACC : TXT);
        }
        if (tr.isEmpty()) {
            g.drawString(f, S("music.empty1", "No tracks found").getString(), x + 10, ly + 4, TXT);
            int yy = ly + 18;
            for (var s : f.split(S("music.empty2", "Drop .ogg / .wav files onto this window or put them into config/ufplus/music").copy(), w - 24)) { g.drawString(f, s, x + 10, yy, DIM); yy += 10; }
        }
        g.disableScissor();
        if (maxScroll > 0) {
            int bh = Math.max(12, lh * vis / tr.size()), by = ly + (int) ((long) (lh - bh) * scroll / maxScroll);
            g.fill(x + w - 11, ly, x + w - 8, ly + lh, 0x55000000);
            g.fill(x + w - 11, by, x + w - 8, by + bh, 0xCCFFFFFF);
        }

        // bottom buttons
        int bw = (w - 18) / 2, by = y + h - 20;
        String[] bt = {S("music.add", "Add track").getString(), S("music.folder", "Open folder").getString()};
        for (int i = 0; i < 2; i++) {
            int bx = x + 6 + i * (bw + 6);
            boolean hv = mx >= bx && mx < bx + bw && my >= by && my < by + 16;
            box(g, bx, by, bw, 16, hv ? 0xFFFFFFFF : BORDER, hv ? 0xFF2A2C60 : 0xFF1C1E44);
            g.drawString(f, bt[i], bx + (bw - f.width(bt[i])) / 2, by + 4, TXT);
        }
        g.pose().popPose();
    }

    // ------------------------------------------------------------------------------------------------ input
    boolean click(int mx, int my, int btn) {
        if (!inside(mx, my)) return false;
        if (btn != 0) return true;
        if (mx >= x + w - 14 && mx < x + w - 3 && my >= y + 3 && my < y + 13) { visible = false; return true; }
        if (my < y + 16) { mode = 1; grabX = mx - x; grabY = my - y; return true; }
        if (my >= y + 32 && my < y + 46 && mx >= seekX() && mx < seekX() + seekW()) {
            if (Music.playing) { mode = 2; seekPrev = seekAt(mx); }
            return true;
        }
        if (my >= y + 50 && my < y + 66) {
            for (int i = 0; i < 6; i++) if (mx >= btnX(i) && mx < btnX(i) + 22) {
                switch (i) {
                    case 0 -> Music.prev();
                    case 1 -> Music.togglePause();
                    case 2 -> Music.stop();
                    case 3 -> Music.next();
                    case 4 -> UfPlus.musicRepeat = !UfPlus.musicRepeat;
                    default -> UfPlus.musicShuffle = !UfPlus.musicShuffle;
                }
                return true;
            }
        }
        if (my >= y + 58 && my < y + 74 && mx >= volX() - 2 && mx < volX() + volW() + 2) { mode = 3; setVol(mx); return true; }
        int ly = listY();
        if (my >= ly && my < ly + listH() && mx >= x + 7 && mx < x + w - 12) {
            int idx = scroll + (my - ly) / ROW;
            if (idx < Music.tracks.size()) Music.play(idx);
            return true;
        }
        int bw = (w - 18) / 2, by = y + h - 20;
        if (my >= by && my < by + 16) {
            if (mx >= x + 6 && mx < x + 6 + bw) Music.browse();
            else if (mx >= x + 12 + bw && mx < x + 12 + 2 * bw) Music.openFolder();
        }
        return true;
    }

    private double seekAt(int mx) { return Math.max(0, Math.min(1, (mx - seekX() - 3) / (double) (seekW() - 6))); }
    private void setVol(int mx) { UfPlus.musicVol = (int) Math.round(Math.max(0, Math.min(1, (mx - volX() - 2) / (double) (volW() - 4))) * 100); }

    boolean drag(int mx, int my) {
        if (mode == 0) return false;
        switch (mode) {
            case 1 -> { x = mx - grabX; y = my - grabY; }
            case 2 -> seekPrev = seekAt(mx);
            default -> setVol(mx);
        }
        return true;
    }

    boolean release() {
        if (mode == 0) return false;
        if (mode == 2) Music.seekFrac(seekPrev);
        mode = 0;
        return true;
    }

    boolean scrolled(int mx, int my, double sy) {
        if (!inside(mx, my)) return false;
        scroll = Math.max(0, Math.min(Math.max(0, Music.tracks.size() - rowsVisible()), scroll - (int) Math.signum(sy) * 3));
        return true;
    }

    // ================================================================================================ standalone host (style 1 / key)
    /** Just the player window over the game: opened by the "Music" button of the style-1 menu and by the player key. */
    static final class PlayerScreen extends Screen {
        PlayerScreen() { super(Component.literal("Music")); }
        @Override protected void init() { Music.win.open(); }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) { Music.win.render(g, mx, my); }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
        @Override public boolean mouseClicked(double mx, double my, int b) { return Music.win.click((int) mx, (int) my, b) || super.mouseClicked(mx, my, b); }
        @Override public boolean mouseDragged(double mx, double my, int b, double dx, double dy) { return Music.win.drag((int) mx, (int) my) || super.mouseDragged(mx, my, b, dx, dy); }
        @Override public boolean mouseReleased(double mx, double my, int b) { return Music.win.release() || super.mouseReleased(mx, my, b); }
        @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { return Music.win.scrolled((int) mx, (int) my, sy) || super.mouseScrolled(mx, my, sx, sy); }
        @Override public void onFilesDrop(List<Path> files) { Music.addFiles(files); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void removed() { Music.win.visible = false; UfPlus.save(); }
    }
}
