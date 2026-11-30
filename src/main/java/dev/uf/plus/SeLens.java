package dev.uf.plus;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

/**
 * Lens style 1 ("SpaceEngine"): renders SpaceEngine lens-flare presets.
 *
 *  - flares / ghosts: sprite lists from assets/ufplus/lens/*.cfg. Every sprite is a real quad; its star position and colour are
 *    read on the GPU from the star finder (Src), so nothing is read back to the CPU.
 *  - pseudo: screen-space ghosts / halo / dirt / rays texture (camera_pseudo.fsh).
 *
 * Everything is added into one RGBA16F half-res target ({@link #spr}); camera_fx adds it to its own output (flag 4).
 * Textures live in assets/ufplus/textures/lens/ (lower case: resource paths cannot contain capitals).
 */
final class SeLens {
    private static final Logger LOG = LogUtils.getLogger();

    static ShaderInstance spriteShader, pseudoShader;
    static RenderTarget spr;

    // preset file names, index-aligned with UfPlus.RAYSTYLES / SE_GHOSTS / SE_PSEUDO
    static final String[] FLARE_FILES = {"anamorphic", "astroniki", "astroniki2", "astroniki3", "classic", "duality", "eveolution", "eden", "fireinthehole", "nostalgic"};
    static final String[] GHOST_FILES = {"", "anamorphic", "astroniki", "astroniki2", "astroniki3", "astroniki4", "classic", "duality", "eden", "fireinthehole"};
    static final String[] PSEUDO_FILES = {"", "clean_lens", "default", "doc", "shiny"};

    // SpaceEngine's pseudo-lens brightness numbers are tuned for its HDR scene; ours is a 0..1 bright pass, so rescale.
    // Presets with a lens-colour ramp ("Doc") use a different scale in SE (GhostsBright 1.0 vs 0.007).
    static final float GHOST_SCALE = 25f, HALO_SCALE = 25f, GHOST_SCALE_COLOR = 0.15f, HALO_SCALE_COLOR = 3f, RAYS_BRIGHT = 0.07f;   // rays texture brightness at \"Ray brightness\" 1.0

    static final class Gpu {
        String texture = "";
        int dataTex = -1, count;
        boolean ok;
    }

    private static final Map<String, Gpu> SPRITES = new HashMap<>();
    private static final Map<Integer, SeCfg.Pseudo> PSEUDO = new HashMap<>();
    private static final Map<String, int[]> SIZES = new HashMap<>();
    private static final Map<String, Integer> FILTERED = new HashMap<>();

    static boolean ready() { return spriteShader != null && pseudoShader != null; }

    // ---------------------------------------------------------------- resources
    private static String read(String path) throws Exception {
        try (InputStream in = SeLens.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new java.io.FileNotFoundException(path);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);   // some cfgs contain a non-UTF8 degree sign in comments
        }
    }

    private static int[] atlasSize(String name) {
        return SIZES.computeIfAbsent(name, n -> {
            try (InputStream in = SeLens.class.getClassLoader().getResourceAsStream("assets/ufplus/textures/lens/" + n + ".png")) {
                byte[] h = in.readNBytes(24);   // PNG signature (8) + IHDR length/type (8) + width (4) + height (4)
                int w = ((h[16] & 255) << 24) | ((h[17] & 255) << 16) | ((h[18] & 255) << 8) | (h[19] & 255);
                int ht = ((h[20] & 255) << 24) | ((h[21] & 255) << 16) | ((h[22] & 255) << 8) | (h[23] & 255);
                return new int[]{w, ht};
            } catch (Exception e) {
                LOG.warn("[ufplus] cannot read size of lens texture {}", n);
                return new int[]{1024, 1024};
            }
        });
    }

    /** GL id of a lens texture. Asked for every frame: ids change after a resource reload (F3+T), the map lookup is cheap. */
    private static int tex(String name) {
        AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(ResourceLocation.fromNamespaceAndPath("ufplus", "textures/lens/" + name + ".png"));
        int id = t.getId();
        Integer f = FILTERED.get(name);
        if (f == null || f != id) { t.setFilter(true, false); FILTERED.put(name, id); }   // bilinear, no mips (default is nearest)
        return id;
    }

    private static Gpu sprites(String file, String kind) {
        String key = file + "_" + kind;
        Gpu g = SPRITES.get(key);
        if (g != null) return g;
        g = new Gpu();
        SPRITES.put(key, g);   // remember failures too, so a broken preset is not retried every frame
        try {
            SeCfg.Sprites s = SeCfg.parseSprites(read("assets/ufplus/lens/" + key + ".cfg"));
            int n = s.list.size();
            if (n == 0 || n > 1024) { LOG.warn("[ufplus] lens preset {} has {} sprites", key, n); return g; }
            int[] wh = atlasSize(s.texture);
            float[] d = new float[n * 16];
            for (int i = 0; i < n; i++) {
                SeCfg.Sprite p = s.list.get(i);
                int o = i * 16;
                d[o] = p.r; d[o + 1] = p.g; d[o + 2] = p.b; d[o + 3] = p.chroma;
                d[o + 4] = p.bc * s.brightAll; d[o + 5] = p.be * s.brightAll; d[o + 6] = p.sc * s.scaleAll; d[o + 7] = p.se * s.scaleAll;
                d[o + 8] = p.aspect; d[o + 9] = p.pos; d[o + 10] = p.ac; d[o + 11] = p.ae;
                float ins = p.w > 4f && p.h > 4f ? 0.5f : 0f;   // half-texel inset: no bleeding from the neighbouring tile
                d[o + 12] = (p.x + ins) / wh[0]; d[o + 13] = (p.y + ins) / wh[1]; d[o + 14] = (p.w - 2 * ins) / wh[0]; d[o + 15] = (p.h - 2 * ins) / wh[1];
            }
            int id = TextureUtil.generateTextureId();
            FloatBuffer fb = MemoryUtil.memAllocFloat(d.length);
            try {
                fb.put(d).flip();
                GlStateManager._bindTexture(id);
                GlStateManager._texParameter(3553, 10240, 9728);   // nearest: this is a data table
                GlStateManager._texParameter(3553, 10241, 9728);
                GlStateManager._texParameter(3553, 10242, 33071);
                GlStateManager._texParameter(3553, 10243, 33071);
                GL11.glTexImage2D(3553, 0, GL30.GL_RGBA32F, 4, n, 0, GL11.GL_RGBA, GL11.GL_FLOAT, fb);
                GlStateManager._bindTexture(0);
            } finally { MemoryUtil.memFree(fb); }
            g.texture = s.texture; g.dataTex = id; g.count = n; g.ok = true;
        } catch (Exception e) {
            LOG.warn("[ufplus] cannot load lens preset {}: {}", key, e.toString());
        }
        return g;
    }

    private static SeCfg.Pseudo pseudoCfg(int idx) {
        if (PSEUDO.containsKey(idx)) return PSEUDO.get(idx);   // null is cached too (broken preset: log once)
        SeCfg.Pseudo p = null;
        try { p = SeCfg.parsePseudo(read("assets/ufplus/lens/" + PSEUDO_FILES[idx] + "_pseudo.cfg")); }
        catch (Exception e) { LOG.warn("[ufplus] cannot load pseudo lens {}: {}", PSEUDO_FILES[idx], e.toString()); }
        PSEUDO.put(idx, p);
        return p;
    }

    // ---------------------------------------------------------------- render target (RGBA16F so overlapping sprites add up linearly)
    private static RenderTarget fitF(RenderTarget t, int w, int h) {
        if (t == null) t = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        else if (t.width != w || t.height != h) t.resize(w, h, Minecraft.ON_OSX);
        else return t;
        t.setFilterMode(9729);
        GlStateManager._bindTexture(t.getColorTextureId());   // create/resize gives RGBA8: respecify the same texture as half-float
        GL11.glTexImage2D(3553, 0, GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, 0L);
        GlStateManager._bindTexture(0);
        return t;
    }

    // ---------------------------------------------------------------- diagnostics (one log line every 5 s while the SE lens is active)
    private static long diagAt;
    private static boolean diagNow, warnedNotReady;
    private static String srcInfo = "n/a";
    private static int draws;

    static void warnNotReady() {
        if (warnedNotReady) return;
        warnedNotReady = true;
        LOG.warn("[ufplus] SE lens style is selected but its shaders are not loaded (sprite={}, pseudo={}): falling back to the default lens", spriteShader != null, pseudoShader != null);
    }

    /** Call right after the star-finder pass, while its 5x1 target is bound: reads the 5 pixels back (only once per 5 s) to log what it found. */
    static void debugSrc() {
        diagNow = System.nanoTime() - diagAt > 5_000_000_000L;
        if (!diagNow) return;
        ByteBuffer bb = MemoryUtil.memAlloc(20);
        try {
            GL11.glReadPixels(0, 0, 5, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, bb);
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < 5; k++) {
                int r = bb.get(k * 4) & 255, g = bb.get(k * 4 + 1) & 255, b = bb.get(k * 4 + 2) & 255, a = bb.get(k * 4 + 3) & 255;
                double x = r / 255.0 + g / 65025.0, y = b / 255.0 + a / 65025.0;
                sb.append(x + y < 0.001 ? "-" : String.format(Locale.ROOT, "(%.3f,%.3f)", x, y)).append(k < 4 ? " " : "");
            }
            srcInfo = sb.toString();
        } finally { MemoryUtil.memFree(bb); }
    }

    // ---------------------------------------------------------------- drawing
    private static void drawSprites(Gpu g, RenderTarget bT, RenderTarget sT, float aspect, float bright, float size) {
        if (g == null || !g.ok) return;
        ShaderInstance s = spriteShader;
        s.setSampler("Data", g.dataTex);
        s.setSampler("Src", sT.getColorTextureId());
        s.setSampler("Bright", bT.getColorTextureId());
        s.setSampler("Atlas", tex(g.texture));
        s.safeGetUniform("Lens").set(aspect, bright, size, 0f);
        RenderSystem.setShader(() -> s);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        for (int k = 0; k < 4; k++) {            // 4 star slots x every sprite of the preset
            for (int i = 0; i < g.count; i++) {
                float code = k * 1024 + i;
                b.addVertex(-1f, -1f, code); b.addVertex(1f, -1f, code); b.addVertex(1f, 1f, code); b.addVertex(-1f, 1f, code);
            }
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        draws++;
    }

    /** Rays texture choices (UfPlus.SE_RAYSTEX): null = taken from the pseudo preset, "" = none. */
    static final String[] RAYSTEX = {null, "", "lensrays", "lensrays2", "blkwtsidernd"};
    /** Dirt texture choices (UfPlus.SE_DIRTTEX). */
    static final String[] DIRTTEX = {null, "", "lensdust", "lensdirt"};

    /**
     * Screen-space layer: ghosts + halo (pseudo preset, "Lens flares" checkbox), rays texture ("Diffraction rays" checkbox), lens dirt ("Lens dirt" checkbox).
     * The preset also supplies the colour ramp and the defaults for rays / dirt texture and dirt dispersal.
     */
    private static void drawPseudo(int pseudoIdx, boolean ghostsOn, boolean raysOn, float raySize, float rayBright, boolean dirtOn, float dirtBright,
                                   int raysSel, int dirtSel, RenderTarget main, RenderTarget bT, RenderTarget sT, int hw, int hh, float bright) {
        SeCfg.Pseudo p = pseudoCfg(pseudoIdx > 0 && pseudoIdx < PSEUDO_FILES.length ? pseudoIdx : 2);   // "None" still lends its texture defaults to rays / dirt
        if (p == null) return;
        String rays = !raysOn ? null : raysSel <= 0 || raysSel >= RAYSTEX.length ? p.rays : RAYSTEX[raysSel].isEmpty() ? null : RAYSTEX[raysSel];
        String dirt = !dirtOn ? null : dirtSel <= 0 || dirtSel >= DIRTTEX.length ? p.dirt : DIRTTEX[dirtSel].isEmpty() ? null : DIRTTEX[dirtSel];
        String color = ghostsOn ? p.color : null;
        if (!ghostsOn && rays == null && dirt == null) return;
        ShaderInstance s = pseudoShader;
        int dummy = bT.getColorTextureId();   // bound but unused when the flag is off
        s.setSampler("Bright", bT.getColorTextureId());
        s.setSampler("Depth", main.getDepthTextureId());
        s.setSampler("Src", sT.getColorTextureId());
        s.setSampler("LensColor", color != null ? tex(color) : dummy);
        s.setSampler("Dirt", dirt != null ? tex(dirt) : dummy);
        s.setSampler("RaysTex", rays != null ? tex(rays) : dummy);
        boolean ramp = color != null;
        float gs = ramp ? GHOST_SCALE_COLOR : GHOST_SCALE, hs = ramp ? HALO_SCALE_COLOR : HALO_SCALE;
        s.safeGetUniform("Ps0").set(ghostsOn ? (float) Math.min(8, Math.max(0, p.ghostsCount)) : 0f, p.ghostsDispersal, ghostsOn ? p.ghostsBright * gs : 0f, p.ghostsBlur);
        s.safeGetUniform("Ps1").set(p.haloRadius, ghostsOn ? p.haloBright * hs : 0f, p.haloBlur, p.chromaticism);
        s.safeGetUniform("Ps2").set(p.dirtBright * dirtBright, p.dirtDispersal, RAYS_BRIGHT * rayBright, (ramp ? 1f : 0f) + (dirt != null ? 2f : 0f) + (rays != null ? 4f : 0f));
        s.safeGetUniform("Screen").set((float) hw, (float) hh, bright, raySize);
        UfPlus.quad(s);
        draws++;
    }

    /**
     * Builds the SpaceEngine lens layer into {@link #spr}.
     * @param rays  flares group (SE "flares" preset, the old "rays" checkbox); @param flare  ghosts + pseudo group (the old "flare" checkbox)
     */
    static void render(RenderTarget main, RenderTarget bT, RenderTarget sT, int hw, int hh,
                       boolean rays, int flareIdx, float raySize, float rayBright,
                       boolean flare, int ghostIdx, int pseudoIdx, float flareBright,
                       boolean dirtOn, float dirtBright, int raysTexSel, int dirtTexSel) {
        if (diagNow) { while (GL11.glGetError() != 0) { } draws = 0; }   // start with a clean error flag so any error below is ours
        spr = fitF(spr, hw, hh);
        spr.setClearColor(0f, 0f, 0f, 0f);
        spr.clear(Minecraft.ON_OSX);
        spr.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);   // additive
        try {
            float aspect = (float) hw / (float) hh;
            drawPseudo(pseudoIdx, flare && pseudoIdx > 0, rays, raySize, rayBright, dirtOn, dirtBright, raysTexSel, dirtTexSel, main, bT, sT, hw, hh, flareBright);
            if (rays && flareIdx >= 0 && flareIdx < FLARE_FILES.length) drawSprites(sprites(FLARE_FILES[flareIdx], "flares"), bT, sT, aspect, rayBright, raySize);
            if (flare && ghostIdx > 0 && ghostIdx < GHOST_FILES.length) drawSprites(sprites(GHOST_FILES[ghostIdx], "ghosts"), bT, sT, aspect, flareBright, 1f);
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            if (diagNow) {
                diagNow = false; diagAt = System.nanoTime();
                int err = GL11.glGetError();
                GlStateManager._bindTexture(spr.getColorTextureId());
                int fmt = GL11.glGetTexLevelParameteri(3553, 0, 4099);   // GL_TEXTURE_INTERNAL_FORMAT: 0x881A = RGBA16F
                GlStateManager._bindTexture(0);
                Gpu f = rays && flareIdx >= 0 && flareIdx < FLARE_FILES.length ? SPRITES.get(FLARE_FILES[flareIdx] + "_flares") : null;
                Gpu g = flare && ghostIdx > 0 && ghostIdx < GHOST_FILES.length ? SPRITES.get(GHOST_FILES[ghostIdx] + "_ghosts") : null;
                LOG.info("[ufplus] SE lens: rays={} flare={} | flares preset={} ghosts preset={} pseudo={} | stars(Src)= {} | draws={} spr={}x{} fmt=0x{} glError=0x{}",
                    rays, flare, f == null ? "-" : f.ok ? f.count + " sprites" : "FAILED", g == null ? "-" : g.ok ? g.count + " sprites" : "FAILED", pseudoIdx,
                    srcInfo, draws, hw, hh, Integer.toHexString(fmt), Integer.toHexString(err));
            }
        }
    }
}
