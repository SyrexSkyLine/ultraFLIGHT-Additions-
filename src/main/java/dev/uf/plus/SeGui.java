package dev.uf.plus;

import static dev.uf.plus.UfPlus.*;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Menu style 2: SpaceEngine-like full GUI.
 * Left: sidebar with sections. Right: scrollable rows (label | control | value). Combo boxes slide a list out under themselves.
 * Works on exactly the same UfPlus fields as the style-1 pages, so nothing else has to know which style is active.
 */
final class SeGui extends Screen {
    static final int BORDER = 0xFF4A4890, ACC = 0xFF9C98F0, TXT = 0xFFE0E0F0, DIM = 0xFF8A8AA8,
        TRACK = 0xFF191B3C, FILL = 0xFF5B58B8, HOVER = 0x30FFFFFF, POP = 0xF0141630;

    /** guiStyle: 1 = style 2 (SpaceEngine-like), 3 = style 4 (copy of the real SpaceEngine menu). The other two styles were removed. */
    static boolean se4() { return guiStyle == 3; }
    static int bg() { return guiStyle == 3 ? 0xC21A1D2B : 0xC00B0E1C; }
    static final int LAV = 0xFF8C88D0;           // style 4 control border

    static int section;    // remembered between openings: 0 camera, 1 space, 2 info, 3 post, 4 sound

    /** Translation with an English fallback, so the mod works even before the lang files get the new keys. */
    static Component S(String k, String fb) { return I18n.exists("ufplus." + k) ? T(k) : Component.literal(fb); }
    static String lbl(String key) { return L(key).getString(); }

    static final DoubleFunction<String> N = UfPlus::num;
    static final DoubleFunction<String> I0 = v -> String.valueOf(Math.round(v));
    static final DoubleFunction<String> F0 = v -> String.format("%.0f", v);

    // ------------------------------------------------------------------------------------------------ state
    private final List<Row> rows = new ArrayList<>();
    private int px, py, pw, ph, sbw, cx, cy, cw, ch, scroll, maxScroll;
    private Row drag;
    private ComboRow open;
    private long openT, secT = System.nanoTime();
    private int popScroll;
    private boolean resetArmed, sbDrag;
    private final MusicWindow mw = Music.win;

    SeGui(int sec) { super(S("se.title", "ufPlus")); section = Math.max(0, Math.min(4, sec)); }
    SeGui() { this(section); }

    private static float ease(long t0, double ms) {
        float t = (float) Math.min(1.0, (System.nanoTime() - t0) / (ms * 1e6));
        float u = 1f - t;
        return 1f - u * u * u;
    }

    @Override protected void init() {
        pw = Math.min(width - 16, 580); ph = Math.min(height - 16, 420);
        px = (width - pw) / 2; py = (height - ph) / 2;
        sbw = Math.max(90, Math.min(140, pw / 4));
        cx = px + sbw + 16; cy = py + 8; cw = pw - sbw - 16 - 16; ch = ph - 16;
        if (mw.visible) Music.scan();
        build();
    }

    private void setSection(int s) {
        if (s == section) return;
        section = s; scroll = 0; secT = System.nanoTime(); build();
    }

    // ------------------------------------------------------------------------------------------------ rows
    abstract class Row {
        int ry, rh;
        int h(int w) { return 18; }
        abstract void draw(GuiGraphics g, int x, int y, int w, int mx, int my);
        boolean click(int mx, int my) { return false; }
    }

    class HeaderRow extends Row {
        final String t; boolean lineOnly; HeaderRow(String t) { this.t = t; }
        @Override int h(int w) { return lineOnly && se4() ? 16 : 24; }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) {
            if (lineOnly && se4()) { if (rows.get(0) != this) g.hLine(x, x + w, y + 8, 0x77D0D0E8); return; }
            g.drawString(font, t, x + 2, y + 9, ACC);
            g.hLine(x, x + w, y + 20, 0xFF7C78C8);
        }
    }

    class NoteRow extends Row {
        final String t; NoteRow(String t) { this.t = t; }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) { g.drawString(font, t, x + 4, y + 5, DIM); }
    }

    static void box(GuiGraphics g, int x, int y, int w, int h, int border, int fill) {
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    void checkBox(GuiGraphics g, int x, int y, boolean on, boolean hov) {
        if (se4()) {
            box(g, x - 1, y - 1, 13, 13, hov ? 0xFFFFFFFF : LAV, 0xFF0E1018);
            if (on) {
                for (int i = 0; i < 3; i++) g.fill(x + 1 + i, y + 4 + i, x + 3 + i, y + 6 + i, 0xFFFFFFFF);
                for (int i = 0; i < 5; i++) g.fill(x + 3 + i, y + 6 - i, x + 5 + i, y + 8 - i, 0xFFFFFFFF);
            }
            return;
        }
        box(g, x, y, 11, 11, hov ? 0xFFFFFFFF : BORDER, 0xFF101230);
        if (on) g.fill(x + 3, y + 3, x + 8, y + 8, ACC);
    }

    class CheckRow extends Row {
        final String label; final BooleanSupplier get; final Consumer<Boolean> set;
        CheckRow(String l, BooleanSupplier g, Consumer<Boolean> s) { label = l; get = g; set = s; }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) {
            boolean hov = mx >= x && mx < x + w && my >= y && my < y + 18 && inContent(mx, my);
            if (hov) g.fill(x, y, x + w, y + 18, HOVER);
            checkBox(g, x + 4, y + 3, get.getAsBoolean(), hov);
            g.drawString(font, label, x + 20, y + 5, TXT);
        }
        @Override boolean click(int mx, int my) { set.accept(!get.getAsBoolean()); return true; }
    }

    class SlRow extends Row {
        final String label; final double min, max; final DoubleSupplier get; final DoubleConsumer set; final DoubleFunction<String> fmt;
        BooleanSupplier on; Consumer<Boolean> setOn;
        int bx, bw, lx;
        SlRow(String l, double min, double max, DoubleSupplier g, DoubleFunction<String> f, DoubleConsumer s) {
            label = l; this.min = min; this.max = max; get = g; fmt = f; set = s;
        }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) {
            lx = x + 4;
            boolean hov = inContent(mx, my) && my >= y && my < y + 18;
            if (on != null) { checkBox(g, x + 4, y + 3, on.getAsBoolean(), hov && mx < x + 18); lx = x + 20; }
            g.drawString(font, label, lx, y + 5, TXT);
            double cur = get.getAsDouble();
            float f = (float) Math.max(0, Math.min(1, (cur - min) / (max - min)));
            if (se4()) {
                bx = x + (int) (w * 0.42); bw = (int) (w * 0.42);
                boolean h4 = hov && mx >= bx && mx < bx + bw || drag == this;
                slider4(g, bx, y + 1, bw, f, h4, mx, my, hov);
                String v4 = fmt.apply(cur);
                g.drawString(font, v4, x + w - 4 - font.width(v4), y + 5, 0xFFFFFFFF);
                return;
            }
            bx = x + (int) (w * 0.46); bw = (int) (w * 0.36);
            boolean h2 = hov && mx >= bx && mx < bx + bw || drag == this;
            box(g, bx, y + 3, bw, 12, h2 ? 0xFFFFFFFF : BORDER, TRACK);
            int kx = bx + 3 + (int) ((bw - 9) * f);
            g.fill(bx + 2, y + 5, kx + 3, y + 13, FILL);
            g.fill(kx, y + 4, kx + 6, y + 14, h2 ? 0xFFFFFFFF : 0xFFD0CEF8);
            String v = fmt.apply(cur);
            g.drawString(font, v, x + w - 4 - font.width(v), y + 5, TXT);
        }
        void setFrom(int mx) {
            double f = se4() ? (mx - bx - 14 - 7) / (double) (bw - 28 - 14) : (mx - bx - 5) / (double) (bw - 10);
            f = Math.max(0, Math.min(1, f));
            set.accept(min + f * (max - min));
        }
        void stepBy(int dir) { set.accept(Math.max(min, Math.min(max, get.getAsDouble() + dir * (max - min) / 20.0))); }
        @Override boolean click(int mx, int my) {
            if (on != null && mx >= lx - 18 && mx < lx - 4) { setOn.accept(!on.getAsBoolean()); return true; }
            if (se4() && mx >= bx && mx < bx + 14) { stepBy(-1); return true; }
            if (se4() && mx >= bx + bw - 14 && mx < bx + bw) { stepBy(1); return true; }
            if (mx >= bx && mx < bx + bw) { drag = this; setFrom(mx); return true; }
            return false;
        }
    }

    /** Style 4 slider: [<] track with a square knob [>], like the SpaceEngine menu. */
    void slider4(GuiGraphics g, int bx, int y, int bw, float f, boolean hov, int mx, int my, boolean rowHov) {
        int h = 16, edge = hov ? 0xFFFFFFFF : LAV;
        g.fill(bx, y, bx + bw, y + h, edge);
        g.fill(bx + 1, y + 1, bx + bw - 1, y + h - 1, 0xFF4B4885);
        g.fill(bx + 1, y + 1, bx + bw - 1, y + 3, 0xFF5E5AA2);              // top bevel
        int tx = bx + 14, tw = bw - 28;
        for (int side = 0; side < 2; side++) {
            int ax = side == 0 ? bx : bx + bw - 14;
            boolean ah = rowHov && mx >= ax && mx < ax + 14 && my >= y && my < y + h;
            g.fill(ax, y, ax + 14, y + h, edge);
            g.fill(ax + 1, y + 1, ax + 13, y + h - 1, ah ? 0xFF8985D2 : 0xFF6A66B0);
            int cx = ax + 7, cy = y + 8;
            if (side == 0) for (int c = 0; c < 4; c++) g.fill(cx - 2 + c, cy - c, cx - 1 + c, cy + c + 1, 0xFFE8E8FA);
            else for (int c = 0; c < 4; c++) g.fill(cx + 2 - c, cy - c, cx + 3 - c, cy + c + 1, 0xFFE8E8FA);
        }
        int kx = tx + (int) ((tw - 14) * f);
        g.fill(kx, y, kx + 14, y + h, 0xFFD8D6F8);
        g.fill(kx + 1, y + 1, kx + 13, y + h - 1, 0xFF7C78C0);
        g.fill(kx + 5, y + 6, kx + 9, y + 10, 0xFFE8E8FA);
    }

    class ComboRow extends Row {
        final String label; final List<String> vals; final IntSupplier get; final IntConsumer set;
        int bx, bw, by, bh = 14;
        ComboRow(String l, List<String> v, IntSupplier g, IntConsumer s) { label = l; vals = v; get = g; set = s; }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) {
            g.drawString(font, label, x + 4, y + 5, TXT);
            boolean s4 = se4();
            if (s4) { bx = x + (int) (w * 0.42); bw = (int) (w * 0.42); by = y + 1; bh = 16; }
            else { bx = x + (int) (w * 0.46); bw = w - (int) (w * 0.46) - 4; by = y + 2; bh = 14; }
            boolean hov = inContent(mx, my) && mx >= bx && mx < bx + bw && my >= by && my < by + bh || open == this;
            box(g, bx, by, bw, bh, hov ? 0xFFFFFFFF : s4 ? LAV : BORDER, s4 ? 0xFF0E1018 : 0xFF101230);
            int i = Math.max(0, Math.min(vals.size() - 1, get.getAsInt()));
            g.drawString(font, font.plainSubstrByWidth(vals.get(i), bw - 20), bx + 4, by + (bh - 8) / 2, TXT);
            int ax = bx + bw - 12, ay = by + (bh - 4) / 2;              // little triangle
            for (int k = 0; k < 4; k++) g.fill(ax + k, ay + k, ax + 8 - k, ay + k + 1, s4 ? 0xFFE8E8FA : ACC);
        }
        @Override boolean click(int mx, int my) {
            if (mx >= bx && mx < bx + bw && my >= by && my < by + bh) {
                open = this; openT = System.nanoTime();
                popScroll = Math.max(0, Math.min(vals.size() - POP_VIS, get.getAsInt() - POP_VIS / 2));
                return true;
            }
            return false;
        }
    }

    class BtnRow extends Row {
        final String label; final Runnable run; int bx, bw;
        BtnRow(String l, Runnable r) { label = l; run = r; }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) {
            bw = Math.min(150, w / 2); bx = x + w - bw - 4;
            boolean hov = inContent(mx, my) && mx >= bx && mx < bx + bw && my >= y + 2 && my < y + 16;
            box(g, bx, y + 2, bw, 14, hov ? 0xFFFFFFFF : se4() ? LAV : BORDER, hov ? 0xFF3A3870 : se4() ? 0xFF2A2858 : 0xFF1C1E44);
            g.drawString(font, label, bx + (bw - font.width(label)) / 2, y + 5, TXT);
        }
        @Override boolean click(int mx, int my) {
            if (mx >= bx && mx < bx + bw && my >= ry + 2 && my < ry + 16) { run.run(); return true; }
            return false;
        }
    }

    class InfoRow extends Row {
        final String k, v; List<FormattedCharSequence> wr = List.of();
        InfoRow(String k, String v) { this.k = k; this.v = v; }
        @Override int h(int w) {
            wr = font.split(Component.literal(v), k.isEmpty() ? w - 8 : w - 118);
            return Math.max(12, 10 * wr.size() + 3);
        }
        @Override void draw(GuiGraphics g, int x, int y, int w, int mx, int my) {
            if (!k.isEmpty()) g.drawString(font, k, x + 4, y + 1, DIM);
            int xx = k.isEmpty() ? x + 4 : x + 114;
            for (int i = 0; i < wr.size(); i++) g.drawString(font, wr.get(i), xx, y + 1 + 10 * i, 0xFFFFFFFF);
        }
    }

    // ------------------------------------------------------------------------------------------------ row helpers
    private void header(String key, String fb) { HeaderRow h = new HeaderRow(S(key, fb).getString()); h.lineOnly = true; rows.add(h); }
    private void combo(String key, List<String> v, IntSupplier g, IntConsumer s) { rows.add(new ComboRow(lbl(key), v, g, s)); }
    private void check(String key, BooleanSupplier g, Consumer<Boolean> s) { rows.add(new CheckRow(lbl(key), g, s)); }
    private void slider(String key, double min, double max, DoubleSupplier g, DoubleFunction<String> f, DoubleConsumer s) { rows.add(new SlRow(lbl(key), min, max, g, f, s)); }
    private void cslider(String key, BooleanSupplier on, Consumer<Boolean> setOn, DoubleSupplier g, DoubleConsumer s) {
        SlRow r = new SlRow(lbl(key), 0, 2, g, N, s); r.on = on; r.setOn = setOn; rows.add(r);
    }

    // ------------------------------------------------------------------------------------------------ sections
    private void build() {
        rows.clear(); open = null; drag = null;
        switch (section) {
            case 0 -> camera();
            case 1 -> space();
            case 2 -> infoSection();
            case 3 -> post();
            default -> sound();
        }
    }

    private void camera() {
        List<String> pn = PROFILES.stream().map(Profile::name).toList();
        header("se.h.tone", "Tone & colour");
        combo("cam.preset", pn, () -> profile, i -> { applyProfile(i); build(); });
        combo("cam.mode", MODES, () -> mode, i -> mode = i);
        combo("cam.tonemap", TONEMAPS, () -> tonemap, i -> tonemap = i);
        check("cam.auto", () -> auto, v -> auto = v);
        slider("cam.maxboost", 0, 4, () -> maxBoost, N, d -> maxBoost = (float) d);
        slider("cam.black", 0, 1, () -> blackLevel, N, d -> blackLevel = (float) d);
        slider("cam.contrast", 0.5, 2, () -> contrast, N, d -> contrast = (float) d);
        slider("cam.saturation", 0, 2, () -> saturation, N, d -> saturation = (float) d);
        slider("cam.temp", -1, 1, () -> temp, N, d -> temp = (float) d);
        slider("cam.tint", -1, 1, () -> tint, N, d -> tint = (float) d);

        header("se.h.lens", "Lens & rays");
        combo("cam.lensstyle", LENSSTYLES, () -> lensStyle, i -> { lensStyle = i; build(); });
        check("cam.rays", () -> raysOn, v -> raysOn = v);
        combo("cam.raystyle", RAYSTYLES, () -> rays, i -> rays = i);
        slider("cam.raysize", 0.2, 3, () -> raySize, N, d -> raySize = (float) d);
        slider("cam.raybright", 0, 4, () -> rayBright, N, d -> rayBright = (float) d);
        check("cam.flare", () -> flare, v -> flare = v);
        if (lensStyle == 1) {
            combo("cam.seghosts", SE_GHOSTS, () -> seGhosts, i -> seGhosts = i);
            combo("cam.sepseudo", SE_PSEUDO, () -> sePseudo, i -> sePseudo = i);
            combo("cam.seraystex", SE_RAYSTEX, () -> seRaysTex, i -> seRaysTex = i);
            check("cam.lensdirt", () -> dirtOn, v -> dirtOn = v);
            combo("cam.sedirttex", SE_DIRTTEX, () -> seDirtTex, i -> seDirtTex = i);
            slider("cam.dirtbright", 0, 4, () -> dirtBright, N, d -> dirtBright = (float) d);
        } else {
            combo("cam.flarestyle", FLARES, () -> flareStyle, i -> flareStyle = i);
        }
        slider("cam.flarebright", 0, 3, () -> flareBright, N, d -> flareBright = (float) d);

        header("se.h.shadow", "Shadows");
        combo("cam.shadow", SHADOWS, () -> shadowMode, i -> { shadowMode = i; if (i == SHADOW_CSM || i == SHADOW_CSM_SSR) Csm.failed = false; build(); });
        combo("cam.stardir", STAR_SRC, () -> starSource, i -> starSource = i);
        slider("cam.shadowstrength", 0, 1, () -> shadowStrength, N, d -> shadowStrength = (float) d);
        slider("cam.shadowrange", 16, 4096, () -> shadowRange, F0, d -> shadowRange = (float) d);
        slider("cam.shadowres", 16, 128, () -> shadowSteps, I0, d -> shadowSteps = (int) Math.round(d));
        check("cam.planetshadows", () -> planetShadows, v -> planetShadows = v);
        slider("cam.shadowmaxocc", 1, ShadowData.MAX, () -> shadowMaxOcc, I0, d -> shadowMaxOcc = (int) Math.round(d));
        slider("cam.shadowstardist", 0, 1, () -> Math.log(shadowMaxStarAu / 0.1) / Math.log(1000.0),
            v -> String.format("%.2f AU", 0.1 * Math.pow(1000.0, v)), d -> shadowMaxStarAu = (float) (0.1 * Math.pow(1000.0, d)));
        if (csmMode()) {
            slider("cam.csmcascades", 1, Csm.MAX, () -> csmCascades, I0, d -> csmCascades = (int) Math.round(d));
            slider("cam.csmdist", 128, 2048, () -> csmDist, F0, d -> csmDist = (float) d);
            slider("cam.csmres", 128, 2048, () -> csmRes, v -> String.valueOf(Math.round(v / 128.0) * 128), d -> csmRes = (int) (Math.round(d / 128.0) * 128));
        }

        header("se.h.ao", "Ambient occlusion");
        combo("cam.ao", AO_MODES, () -> aoMode, i -> { aoMode = i; build(); });
        if (aoMode != 0) {
            slider("cam.aostrength", 0, 1, () -> aoStrength, N, d -> aoStrength = (float) d);
            slider("cam.aoradius", 0.25, 8, () -> aoRadius, N, d -> aoRadius = (float) d);
            slider("cam.aoquality", 1, 4, () -> aoQuality, I0, d -> aoQuality = (int) Math.round(d));
        }
    }

    private void space() {
        List<String> pn = PROFILES.stream().map(Profile::name).toList();
        header("se.h.exposure", "Exposure");
        combo("space.profile", pn, () -> profile, i -> { applyProfile(i); build(); });
        slider("space.exposure", -5, 5, () -> exposure, v -> String.format("%.3f", v), d -> exposure = (float) d);
        header("se.h.limits", "Visibility limits");
        slider("space.planets", 0, 30, () -> magPlanets, UfPlus::mag, d -> magPlanets = (float) d);
        slider("space.stars", 0, 30, () -> magStars, UfPlus::mag, d -> magStars = (float) d);
        slider("space.clusters", 0, 30, () -> magClusters, UfPlus::mag, d -> magClusters = (float) d);
        slider("space.nebulae", 0, 30, () -> magNebulae, UfPlus::mag, d -> magNebulae = (float) d);
        slider("space.galaxies", 0, 30, () -> magGalaxies, UfPlus::mag, d -> magGalaxies = (float) d);
        slider("space.deep", 0, 30, () -> magDeep, UfPlus::mag, d -> magDeep = (float) d);
        check("space.intergalactic", () -> intergalactic, v -> intergalactic = v);
        check("space.inertiaoff", () -> inertiaOff, v -> inertiaOff = v);
        check("ui.ship", () -> PhysicsFlags.shipFree, v -> PhysicsFlags.shipFree = v);
        slider("space.starcolor", 0, 1, () -> starColor, N, d -> starColor = (float) d);
        rows.add(new BtnRow(T("space.default").getString(), () -> { applyProfile(0); build(); }));
        header("se.h.light", "Lighting");
        slider("space.bgglow", 0, 2, () -> bgGlow, N, d -> bgGlow = (float) d);
        slider("space.planetlight", 0, 2, () -> planetLight, N, d -> planetLight = (float) d);
        slider("space.selflum", 0, 2, () -> selfLum, N, d -> selfLum = (float) d);
        slider("space.thermal", 0, 2, () -> thermal, N, d -> thermal = (float) d);
        slider("space.comets", 0, 2, () -> comets, N, d -> comets = (float) d);
        slider("space.auroras", 0, 2, () -> auroras, N, d -> auroras = (float) d);
        check("space.distantplanets", () -> distantPlanetOn, v -> distantPlanetOn = v);
        slider("space.distantplanetsize", 1, 25, () -> distantPlanetSize, N, d -> distantPlanetSize = (float) d);
        rows.add(new NoteRow(T("space.note").getString()));
    }

    private void post() {
        header("water.header", "Water");
        check("water.enabled", () -> waterOn, v -> waterOn = v);
        slider("water.speed", 0, 3, () -> waterSpeed, N, d -> waterSpeed = (float) d);
        slider("water.scale", 0.05, 1.5, () -> waterScale, N, d -> waterScale = (float) d);
        slider("water.strength", 0, 2, () -> waterStrength, N, d -> waterStrength = (float) d);
        slider("water.opacity", 0, 0.8, () -> waterOpacity, N, d -> waterOpacity = (float) d);
        rows.add(new NoteRow(S("water.iris", "Disabled while a shader pack is active").getString()));
        header("post.h.image", "Image");
        slider("post.ca", 0, 3, () -> postCa, N, d -> postCa = (float) d);
        slider("post.fish", 0, 1.5, () -> postFish, N, d -> postFish = (float) d);
        slider("post.vignette", 0, 1, () -> postVignette, N, d -> postVignette = (float) d);
        slider("post.grain", 0, 1, () -> postGrain, N, d -> postGrain = (float) d);
        slider("post.sharpen", 0, 1, () -> postSharpen, N, d -> postSharpen = (float) d);
        slider("post.letterbox", 0, 0.4, () -> postLetterbox, N, d -> postLetterbox = (float) d);
        header("post.h.retro", "Retro");
        slider("post.vhs", 0, 1, () -> postVhs, N, d -> postVhs = (float) d);
        check("post.bodycam", () -> postBodycam, v -> postBodycam = v);
        slider("post.bodycamfish", 0, 1.5, () -> bodycamFish, N, d -> bodycamFish = (float) d);
        slider("post.bodycamca", 0, 3, () -> bodycamCa, N, d -> bodycamCa = (float) d);
        header("post.h.motion", "Motion");
        slider("post.motion", 0, 2, () -> postMotion, N, d -> postMotion = (float) d);
        combo("post.motionmode", MOTION_MODES, () -> motionMode, i -> motionMode = i);
        slider("post.motionstars", 0, 3, () -> motionStars, N, d -> motionStars = (float) d);
        header("post.h.taa", "TAA");
        check("post.taa", () -> taaOn, v -> { taaOn = v; if (!v) Taa.reset(); });
        slider("post.taajitter", 0, 1.5, () -> taaJitter, N, d -> taaJitter = (float) d);
        slider("post.taafeedback", 0.5, 0.98, () -> taaFeedback, N, d -> taaFeedback = (float) d);
        slider("post.taasharpen", 0, 1, () -> taaSharpen, N, d -> taaSharpen = (float) d);
        header("post.h.dof", "Depth of field");
        check("post.dof", () -> postDof, v -> postDof = v);
        check("post.dofauto", () -> dofAuto, v -> dofAuto = v);
        slider("post.dofautospeed", 0.5, 10, () -> dofSpeed, v -> String.format("%.1f", v), d -> dofSpeed = (float) d);
        slider("post.doffocus", 0, 1, () -> Math.log(Math.max(1.0, dofFocus)) / Math.log(4000.0),
            v -> String.format("%.0f", Math.pow(4000.0, v)), d -> dofFocus = (float) Math.pow(4000.0, d));
        slider("post.dofaperture", 0, 4, () -> dofAperture, N, d -> dofAperture = (float) d);
        slider("post.dofmax", 0, 32, () -> dofMax, F0, d -> dofMax = (float) d);
        slider("post.dofdisp", 0, 1, () -> dofDisp, N, d -> dofDisp = (float) d);
        slider("post.dofsky", 0, 1, () -> dofSky, N, d -> dofSky = (float) d);
        header("post.h.bloom", "Bloom (CoD)");
        check("post.bloom", () -> bloomOn, v -> bloomOn = v);
        slider("post.bloomamt", 0, 2, () -> bloomAmt, N, d -> bloomAmt = (float) d);
        slider("post.bloomthr", 0, 1, () -> bloomThr, N, d -> bloomThr = (float) d);
        slider("post.bloomscatter", 0.2, 1, () -> bloomScatter, N, d -> bloomScatter = (float) d);
        header("post.h.volm", "Volumetric rays (real)");
        check("post.volm", () -> postVolumetric, v -> postVolumetric = v);
        slider("post.volmdensity", 0, 4, () -> volmDensity, N, d -> volmDensity = (float) d);
        slider("post.volmaniso", 0, 0.95, () -> volmAniso, N, d -> volmAniso = (float) d);
        slider("post.volmint", 0, 3, () -> volmIntensity, N, d -> volmIntensity = (float) d);
        rows.add(new NoteRow(lbl("post.volm.note")));
        header("post.h.vol", "God rays (screen-space)");
        check("post.vol", () -> postVol, v -> postVol = v);
        slider("post.volint", 0, 2, () -> volIntensity, N, d -> volIntensity = (float) d);
        slider("post.voldecay", 0.8, 0.995, () -> volDecay, v -> String.format("%.3f", v), d -> volDecay = (float) d);
        slider("post.vollen", 0.2, 1, () -> volLength, N, d -> volLength = (float) d);
        header("post.h.lens", "Lens layer");
        slider("post.lenscontrast", 0.5, 2, () -> lensContrast, N, d -> lensContrast = (float) d);
        slider("post.lenssat", 0, 2, () -> lensSat, N, d -> lensSat = (float) d);
        cslider("post.lxstreak", () -> lxStreak, v -> lxStreak = v, () -> lxStreakAmt, d -> lxStreakAmt = (float) d);
        slider("post.lxstreaklen", 0.05, 0.6, () -> lxStreakLen, N, d -> lxStreakLen = (float) d);
        cslider("post.lxhalo", () -> lxHalo, v -> lxHalo = v, () -> lxHaloAmt, d -> lxHaloAmt = (float) d);
        slider("post.lxharadius", 0.05, 0.5, () -> lxHaloRadius, N, d -> lxHaloRadius = (float) d);
        cslider("post.lxprism", () -> lxPrism, v -> lxPrism = v, () -> lxPrismAmt, d -> lxPrismAmt = (float) d);
        cslider("post.lxdrops", () -> lxDrops, v -> lxDrops = v, () -> lxDropsAmt, d -> lxDropsAmt = (float) d);
        cslider("post.lxring", () -> lxRing, v -> lxRing = v, () -> lxRingAmt, d -> lxRingAmt = (float) d);
        cslider("post.lxbloom", () -> lxBloom, v -> lxBloom = v, () -> lxBloomAmt, d -> lxBloomAmt = (float) d);
        rows.add(new NoteRow(lbl("post.note")));
    }

    private void sound() {
        header("se.h.sound", "Sound");
        rows.add(new SlRow(S("music.vol", "Music volume").getString(), 0, 100, () -> musicVol, I0, d -> musicVol = (int) Math.round(d)));
        check("music.events", () -> musicEvents, v -> musicEvents = v);
        rows.add(new BtnRow(S("music.open", "Music player").getString(), () -> { if (mw.visible) mw.visible = false; else mw.open(); }));
    }

    private void infoSection() {
        loadBodies();
        if (shown == null || shown.isEmpty()) { rows.add(new NoteRow(TS("info.nodata"))); return; }
        List<String> names = shown.stream().map(b -> b.name).toList();
        combo("info.body", names, () -> Math.max(0, Math.min(names.size() - 1, sel)), i -> { sel = i; build(); });
        for (String[] r : UfPlus.info(shown.get(Math.max(0, Math.min(shown.size() - 1, sel))))) {
            if (r[0].startsWith("#")) rows.add(new HeaderRow(r[0].substring(1)));
            else rows.add(new InfoRow(r[0], r[1]));
        }
        rows.add(new NoteRow(TS("info.est")));
    }

    // ------------------------------------------------------------------------------------------------ rendering
    private static final int POP_VIS = 9, POP_ROW = 13;

    boolean inContent(int mx, int my) { return mx >= cx - 4 && mx < cx + cw + 6 && my >= cy && my < cy + ch; }

    /** {x, y, w, h(full)} of the open combo's list, placed under the box, or above it when there is no room. */
    private int[] popRect() {
        int n = Math.min(open.vals.size(), POP_VIS), hh = n * POP_ROW + 2;
        int y = open.by + open.bh + 1;
        if (y + hh > height - 2) y = Math.max(2, open.by - hh - 1);
        return new int[]{open.bx, y, open.bw, hh};
    }

    private static final String[] SEC = {"tab.camera", "tab.space", "tab.info", "tab.post", "tab.sound"};

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }   // keep the world visible: you see the grade change live

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        // panel
        if (se4()) g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0x55FFFFFF); else g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, BORDER);
        g.fill(px, py, px + pw, py + ph, bg());
        if (se4()) g.vLine(px + sbw, py + 28, py + ph - 28, 0xFF8C88D8); else g.vLine(px + sbw, py + 10, py + ph - 10, 0xFF7C78C8);

        // sidebar
        for (int i = 0; i < SEC.length; i++) {
            int y = py + 18 + i * 24;
            boolean act = i == section, hov = mx >= px + 4 && mx < px + sbw - 4 && my >= y - 5 && my < y + 15;
            if (hov && !act) g.fill(px + 4, y - 5, px + sbw - 4, y + 15, HOVER);
            String t = T(SEC[i]).getString();
            g.drawString(font, t, px + 12, y, act ? 0xFFFFFFFF : hov ? 0xFFE8E8FF : TXT);
            if (act) g.hLine(px + 8, px + sbw - 12, y + 11, 0xFFFFFFFF);
        }
        String rs = (resetArmed ? L("resetall.confirm") : L("resetall")).getString();
        int ry = py + ph - 42, sy = py + ph - 22;
        boolean hr = mx >= px + 4 && mx < px + sbw - 4 && my >= ry - 4 && my < ry + 12, hs = mx >= px + 4 && mx < px + sbw - 4 && my >= sy - 4 && my < sy + 12;
        if (hr) g.fill(px + 4, ry - 4, px + sbw - 4, ry + 12, HOVER);
        if (hs) g.fill(px + 4, sy - 4, px + sbw - 4, sy + 12, HOVER);
        g.drawString(font, font.plainSubstrByWidth(rs, sbw - 20), px + 12, ry, resetArmed ? 0xFFFF9090 : TXT);
        g.drawString(font, font.plainSubstrByWidth(S("style.btn", "Menu style").getString(), sbw - 20), px + 12, sy, DIM);

        // content (slides in from the right when the section changes)
        int total = 0;
        for (Row r : rows) { r.rh = r.h(cw); total += r.rh; }
        maxScroll = Math.max(0, total - ch + 4);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        int off = (int) ((1f - ease(secT, 180)) * 28);
        int y = cy - scroll;
        g.enableScissor(cx - 4, cy, cx + cw + 8, cy + ch);
        for (Row r : rows) {
            r.ry = y;
            if (y + r.rh > cy && y < cy + ch) r.draw(g, cx + off, y, cw, open != null ? -1000 : mx, my);
            y += r.rh;
        }
        g.disableScissor();
        if (maxScroll > 0 && se4()) {
            int sx = px + pw - 15, tt = cy + 14, tb = cy + ch - 14, th = tb - tt;
            int bh = Math.max(20, th * ch / (ch + maxScroll)), by = tt + (int) ((long) (th - bh) * scroll / maxScroll);
            g.fill(sx, cy, sx + 12, cy + ch, 0x66000000);
            for (int side = 0; side < 2; side++) {
                int ay = side == 0 ? cy : cy + ch - 14, cxm = sx + 6, cym = ay + 7;
                box(g, sx, ay, 12, 14, LAV, 0xFF6A66B0);
                if (side == 0) for (int c = 0; c < 3; c++) g.fill(cxm - c, cym - 1 + c, cxm + c + 1, cym + c, 0xFFE8E8FA);
                else for (int c = 0; c < 3; c++) g.fill(cxm - c, cym + 1 - c, cxm + c + 1, cym + 2 - c, 0xFFE8E8FA);
            }
            box(g, sx, by, 12, bh, 0xFFD8D6F8, 0xFF7C78C0);
            for (int k = -1; k <= 1; k++) g.hLine(sx + 3, sx + 8, by + bh / 2 + k * 2, 0xFFE8E8FA);
        } else if (maxScroll > 0) {
            int bh = Math.max(20, ch * ch / (ch + maxScroll)), by = cy + (int) ((long) (ch - bh) * scroll / maxScroll);
            g.fill(px + pw - 8, cy, px + pw - 5, cy + ch, 0x55000000);
            g.fill(px + pw - 8, by, px + pw - 5, by + bh, 0xCCFFFFFF);
        }

        // sliding combo list
        if (open != null) {
            int[] r = popRect();
            int n = open.vals.size(), vis = Math.min(n, POP_VIS), cur = open.get.getAsInt();
            int shown = (int) (r[3] * ease(openT, 170));
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            g.enableScissor(r[0], r[1], r[0] + r[2], r[1] + shown);
            box(g, r[0], r[1], r[2], r[3], se4() ? LAV : 0xFFFFFFFF, se4() ? 0xF00E1018 : POP);
            for (int i = 0; i < vis; i++) {
                int idx = popScroll + i, yy = r[1] + 1 + i * POP_ROW;
                boolean hv = mx >= r[0] && mx < r[0] + r[2] && my >= yy && my < yy + POP_ROW;
                if (hv) g.fill(r[0] + 1, yy, r[0] + r[2] - 1, yy + POP_ROW, 0x55808CFF);
                g.drawString(font, font.plainSubstrByWidth(open.vals.get(idx), r[2] - 12), r[0] + 4, yy + 3, idx == cur ? ACC : TXT);
            }
            if (n > vis) {
                int bh = Math.max(8, r[3] * vis / n), bb = r[1] + (int) ((long) (r[3] - bh) * popScroll / (n - vis));
                g.fill(r[0] + r[2] - 4, bb, r[0] + r[2] - 2, bb + bh, 0xCCFFFFFF);
            }
            g.disableScissor();
            g.pose().popPose();
        }
        mw.render(g, mx, my);
    }

    // ------------------------------------------------------------------------------------------------ input
    @Override public boolean mouseClicked(double dx, double dy, int btn) {
        int mx = (int) dx, my = (int) dy;
        if (open != null) {                                           // the list swallows every click while it is open
            int[] r = popRect();
            ComboRow c = open;
            open = null;
            if (btn == 0 && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                int idx = popScroll + (my - r[1] - 1) / POP_ROW;
                if (idx >= 0 && idx < c.vals.size()) c.set.accept(idx);
            }
            return true;
        }
        if (mw.visible && mw.click(mx, my, btn)) return true;
        if (btn != 0) return super.mouseClicked(dx, dy, btn);
        if (se4() && maxScroll > 0 && mx >= px + pw - 15 && mx < px + pw - 3 && my >= cy && my < cy + ch) {
            if (my < cy + 14) scroll = Math.max(0, scroll - 24);
            else if (my >= cy + ch - 14) scroll = Math.min(maxScroll, scroll + 24);
            else { sbDrag = true; scrollFromMouse(my); }
            return true;
        }
        for (int i = 0; i < SEC.length; i++) {
            int y = py + 18 + i * 24;
            if (mx >= px + 4 && mx < px + sbw - 4 && my >= y - 5 && my < y + 15) { setSection(i); return true; }
        }
        int ry = py + ph - 42, sy = py + ph - 22;
        if (mx >= px + 4 && mx < px + sbw - 4 && my >= ry - 4 && my < ry + 12) {
            if (!resetArmed) resetArmed = true; else { resetArmed = false; resetAll(); build(); }
            return true;
        }
        if (mx >= px + 4 && mx < px + sbw - 4 && my >= sy - 4 && my < sy + 12) { minecraft.setScreen(new StyleScreen()); return true; }
        if (inContent(mx, my)) {
            for (Row r : new ArrayList<>(rows)) {
                if (my >= r.ry && my < r.ry + r.rh && r.click(mx, my)) return true;
            }
        }
        return super.mouseClicked(dx, dy, btn);
    }

    private void scrollFromMouse(int my) {
        int tt = cy + 14, th = ch - 28, bh = Math.max(20, th * ch / (ch + maxScroll));
        double f = Math.max(0, Math.min(1, (my - tt - bh / 2.0) / Math.max(1, th - bh)));
        scroll = (int) Math.round(f * maxScroll);
    }

    @Override public boolean mouseDragged(double mx, double my, int btn, double ddx, double ddy) {
        if (sbDrag) { scrollFromMouse((int) my); return true; }
        if (mw.drag((int) mx, (int) my)) return true;
        if (drag instanceof SlRow s) { s.setFrom((int) mx); return true; }
        return super.mouseDragged(mx, my, btn, ddx, ddy);
    }

    @Override public boolean mouseReleased(double mx, double my, int btn) {
        if (sbDrag) { sbDrag = false; return true; }
        if (mw.release()) return true;
        if (drag != null) { drag = null; return true; }
        return super.mouseReleased(mx, my, btn);
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (open != null) {
            int n = open.vals.size();
            popScroll = Math.max(0, Math.min(Math.max(0, n - POP_VIS), popScroll - (int) Math.signum(sy) * 2));
            return true;
        }
        if (mw.scrolled((int) mx, (int) my, sy)) return true;
        if (maxScroll > 0 && mx >= px + sbw) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(sy) * 24));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override public void onFilesDrop(List<java.nio.file.Path> files) { Music.addFiles(files); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { save(); }

    // ================================================================================================ style chooser
    /** Shown on the first press of the menu key (guiStyle == -1) and from the "Menu style" button: two cards, style 2 (guiStyle 1) and style 4 (guiStyle 3). */
    static final class StyleScreen extends Screen {
        private static final int[] STYLES = {1, 3};
        private int cw, pvh, x0, y0;

        StyleScreen() { super(S("style.title", "Choose menu style")); }

        @Override protected void init() {
            cw = Math.max(110, Math.min(230, (width - 50) / 2));
            pvh = cw * 5 / 8;
            x0 = width / 2 - (2 * cw + 14) / 2;
            y0 = height / 2 - (pvh + 30) / 2;
        }

        private void pick(int s) {
            guiStyle = s;
            save();
            minecraft.setScreen(new SeGui(section));
        }

        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            super.render(g, mx, my, pt);       // vanilla dim background + widgets
            g.drawCenteredString(font, title, width / 2, y0 - 26, 0xFFFFFFFF);
            for (int i = 0; i < STYLES.length; i++) {
                int st = STYLES[i];
                int x = x0 + i * (cw + 14);
                boolean hov = mx >= x && mx < x + cw && my >= y0 && my < y0 + pvh + 24;
                g.fill(x - 2, y0 - 2, x + cw + 2, y0 + pvh + 26, hov ? 0xFFFFFFFF : guiStyle == st ? ACC : 0xFF3A3A5A);
                g.fill(x - 1, y0 - 1, x + cw + 1, y0 + pvh + 25, 0xFF0C0E1A);
                if (st == 1) previewSe(g, x, y0, cw, pvh, 0xC00D1020, false);
                else previewSe4(g, x, y0, cw, pvh);
                String name = st == 1 ? S("style.s2", "Style 2: SpaceEngine").getString() : S("style.s4", "Style 4: SpaceEngine classic").getString();
                name = font.plainSubstrByWidth(name, cw);
                if (guiStyle == st) name += "  (" + S("style.current", "current").getString() + ")";
                g.drawCenteredString(font, name, x + cw / 2, y0 + pvh + 9, hov ? 0xFFFFFFFF : TXT);
            }
            g.drawCenteredString(font, S("style.hint", "You can change this later with the \"Menu style\" button").getString(), width / 2, y0 + pvh + 40, DIM);
        }

        @Override public boolean mouseClicked(double dx, double dy, int btn) {
            if (btn == 0) {
                for (int i = 0; i < STYLES.length; i++) {
                    int x = x0 + i * (cw + 14);
                    if (dx >= x && dx < x + cw && dy >= y0 && dy < y0 + pvh + 24) { pick(STYLES[i]); return true; }
                }
            }
            return super.mouseClicked(dx, dy, btn);
        }

        @Override public boolean isPauseScreen() { return false; }

        /** Mini sketch of the new look: bordered dark panel, sidebar with underline, rows with value, a combo with its list slid out. */
        private static void backdrop(GuiGraphics g, int x, int y, int w, int h) {     // fake nebula behind a translucent panel
            g.fill(x, y, x + w, y + h, 0xFF4A1018);
            g.fill(x, y + h / 2, x + w, y + h, 0xFF1E3A66);
            g.fill(x + w * 2 / 3, y + 4, x + w * 2 / 3 + 10, y + 14, 0xFFC04A2A);
        }

        private static void previewSe(GuiGraphics g, int x, int y, int w, int h, int panel, boolean back) {
            if (back) backdrop(g, x, y, w, h); else g.fill(x, y, x + w, y + h, 0xFF0A0C18);
            g.fill(x + 6, y + 6, x + w - 6, y + h - 6, BORDER);
            g.fill(x + 7, y + 7, x + w - 7, y + h - 7, panel);
            int sb = Math.max(30, w / 5);
            for (int i = 0; i < 5; i++) {
                int ty = y + 14 + i * 9;
                g.fill(x + 13, ty, x + 13 + (i == 1 ? 26 : 20), ty + 3, i == 1 ? 0xFFFFFFFF : DIM);
                if (i == 1) g.fill(x + 13, ty + 5, x + 13 + 26, ty + 6, 0xFFFFFFFF);
            }
            g.fill(x + sb + 12, y + 12, x + sb + 13, y + h - 12, 0xFF7C78C8);
            int cx0 = x + sb + 20, cw0 = x + w - 14 - cx0, rows = Math.max(3, (h - 28) / 11);
            for (int r = 0; r < rows; r++) {
                int ry = y + 14 + r * 11;
                g.fill(cx0, ry + 2, cx0 + cw0 * 30 / 100, ry + 4, TXT);
                int sx = cx0 + cw0 * 38 / 100, sw = cw0 * 46 / 100;
                if (r == 1) {                                          // combo box
                    g.fill(sx, ry, sx + sw + cw0 * 10 / 100, ry + 7, 0xFFFFFFFF);
                    g.fill(sx + 1, ry + 1, sx + sw + cw0 * 10 / 100 - 1, ry + 6, 0xFF101230);
                    continue;
                }
                g.fill(sx, ry, sx + sw, ry + 7, BORDER);
                g.fill(sx + 1, ry + 1, sx + sw - 1, ry + 6, TRACK);
                int f = sw * (25 + (r * 23) % 60) / 100;
                g.fill(sx + 1, ry + 1, sx + f, ry + 6, FILL);
                g.fill(sx + f - 1, ry, sx + f + 3, ry + 7, 0xFFD0CEF8);
                g.fill(cx0 + cw0 - 8, ry + 2, cx0 + cw0, ry + 4, DIM);
            }
            int ly = y + 14 + 11 + 8, sx = cx0 + cw0 * 38 / 100, lw = cw0 * 56 / 100;   // the slid-out list of the combo
            g.fill(sx, ly, sx + lw, ly + 28, 0xFFFFFFFF);
            g.fill(sx + 1, ly + 1, sx + lw - 1, ly + 27, POP);
            for (int i = 0; i < 3; i++) {
                if (i == 1) g.fill(sx + 1, ly + 2 + i * 8, sx + lw - 1, ly + 10 + i * 8, 0x55808CFF);
                g.fill(sx + 4, ly + 5 + i * 8, sx + 4 + lw * (50 + i * 10) / 100 - 8, ly + 7 + i * 8, i == 1 ? ACC : TXT);
            }
        }

        /** Style 4 sketch: dark grey-blue panel, sidebar, divider, rows with [<] track [>] sliders and a dropdown. */
        private static void previewSe4(GuiGraphics g, int x, int y, int w, int h) {
            backdrop(g, x, y, w, h);
            g.fill(x + 6, y + 6, x + w - 6, y + h - 6, 0x55FFFFFF);
            g.fill(x + 7, y + 7, x + w - 7, y + h - 7, 0xC21A1D2B);
            int sb = Math.max(30, w / 5);
            for (int i = 0; i < 6; i++) {
                int ty = y + 14 + i * 8;
                g.fill(x + 13, ty, x + 13 + (i == 1 ? 26 : 20), ty + 3, i == 1 ? 0xFFFFFFFF : DIM);
                if (i == 1) g.fill(x + 13, ty + 5, x + 13 + 26, ty + 6, 0xFFFFFFFF);
            }
            g.fill(x + sb + 12, y + 14, x + sb + 13, y + h - 14, 0xFF8C88D8);
            int cx0 = x + sb + 20, cw0 = x + w - 20 - cx0, rows = Math.max(3, (h - 28) / 11);
            for (int r = 0; r < rows; r++) {
                int ry = y + 12 + r * 11;
                g.fill(cx0, ry + 2, cx0 + cw0 * 28 / 100, ry + 4, TXT);
                int sx = cx0 + cw0 * 38 / 100, sw = cw0 * 52 / 100;
                if (r == 2) { g.fill(sx, ry, sx + sw, ry + 8, LAV); g.fill(sx + 1, ry + 1, sx + sw - 1, ry + 7, 0xFF0E1018); continue; }
                g.fill(sx, ry, sx + sw, ry + 8, LAV);
                g.fill(sx + 1, ry + 1, sx + sw - 1, ry + 7, 0xFF4B4885);
                g.fill(sx + 1, ry + 1, sx + 5, ry + 7, 0xFF6A66B0);
                g.fill(sx + sw - 5, ry + 1, sx + sw - 1, ry + 7, 0xFF6A66B0);
                int kx = sx + 6 + (sw - 18) * (20 + (r * 27) % 60) / 100;
                g.fill(kx, ry, kx + 5, ry + 8, 0xFFD8D6F8);
            }
        }
    }
}
