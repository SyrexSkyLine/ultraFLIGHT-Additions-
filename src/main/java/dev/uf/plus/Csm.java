package dev.uf.plus;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import dev.uf.plus.mixin.LevelRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Cascaded shadow maps for the star light.
 * Everything is in CAMERA-RELATIVE world space (same space chunk sections are drawn in), so the cascade matrices
 * map "view -> world-relative" (transpose of the rotation-only View) -> light clip space.
 * Each cascade = a sphere around its frustum slice, texel-snapped so shadows do not shimmer when the camera moves.
 */
final class Csm {
    static final int MAX = 6;
    static final float CASTER_EXTENT = 1024f;            // how far toward the star blocks still cast into the map
    static final RenderTarget[] maps = new RenderTarget[MAX];
    static final Matrix4f[] vp = new Matrix4f[MAX];
    static final float[] far = new float[MAX], rad = new float[MAX];
    static int count, res;
    static float dist;
    static boolean failed;
    static volatile String status = "waiting for the first frame";   // shown on screen while CSM is selected but not drawing
    /** Camera position (world) and "keep sections behind the camera" switch, read by FrustumWideMixin / SodiumViewportMixin. */
    static volatile double camX, camY, camZ;
    static volatile boolean wide;
    static final boolean WIDE_ALLOWED = Boolean.getBoolean("ufplus.wide");   // opt-in: the frustum mixins affect every frustum test (entities, block entities, Sable ships)
    static volatile float wideDist = 512f;
    /** True = pretend this box is inside the camera frustum, so chunk sections BEHIND the player stay in the render list and keep casting shadows. */
    static boolean wideKeep(double cx, double cy, double cz) {
        if (!WIDE_ALLOWED || !wide) return false;
        double dx = cx - camX, dy = cy - camY, dz = cz - camZ, r = wideDist + 48.0;
        return dx * dx + dy * dy + dz * dz < r * r;
    }
    static final boolean DEBUG = System.getProperty("ufplus.debug") != null;       // log what the CSM pass does every 3 s
    static final boolean VIEW = System.getProperty("ufplus.csmdebug") != null;     // shader paints cascades: R/G/B/Y/M/C, grey = outside, red = no maps
    static long lastLog;
    static void log(String m) { if (DEBUG && System.currentTimeMillis() - lastLog > 3000) { lastLog = System.currentTimeMillis(); System.out.println("[ufplus] CSM " + m); } }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private static RenderTarget target(int i, int size) {
        RenderTarget t = maps[i];
        if (t == null) maps[i] = t = new TextureTarget(size, size, true, Minecraft.ON_OSX);
        else if (t.width != size || t.height != size) t.resize(size, size, Minecraft.ON_OSX);
        return t;
    }

    /** Renders all cascades. Returns false (and the shader then skips CSM) when there is no star direction yet. */
    static boolean render(Minecraft mc, RenderTarget main, Matrix4f proj, Matrix4f view, float[] star, int n, int size, float distance, float partial) {
        count = 0;
        if (failed) { log("disabled after an earlier failure"); return false; }   // status already holds the exception
        if (mc.levelRenderer == null || star[3] <= 0f || star[0] * star[0] + star[1] * star[1] + star[2] * star[2] < 0.25f) {
            status = "no star direction (sky renderer gave none, star finder has not seen one)"; log("no star direction this frame (star=" + star[0] + "," + star[1] + "," + star[2] + " ang=" + star[3] + ") -> shadows skipped");
            return false;
        }
        n = clamp(n, 1, MAX); size = clamp(size, 128, 2048);
        distance = Math.max(128f, Math.min(2048f, distance));

        Matrix4f invView = new Matrix4f(view).invert();
        Vector3f L = invView.transformDirection(new Vector3f(star[0], star[1], star[2])).normalize();   // to the star, camera-relative world
        boolean up = Math.abs(L.y) > 0.99f;
        Matrix4f lightView = new Matrix4f().lookAt(0, 0, 0, -L.x, -L.y, -L.z, up ? 1 : 0, up ? 0 : 1, 0);

        float tanX = 1f / proj.m00(), tanY = 1f / proj.m11();
        final float near = 0.1f, lambda = 0.8f;
        Matrix4f[] lv = new Matrix4f[n], lp = new Matrix4f[n];
        Vector3f[] cc = new Vector3f[n];
        float prev = near;
        Vector3f[] c = new Vector3f[8];
        for (int i = 0; i < n; i++) {
            float f = (i + 1) / (float) n;
            float fz = i == n - 1 ? distance : lambda * near * (float) Math.pow(distance / near, f) + (1f - lambda) * (near + (distance - near) * f);
            Vector3f ctr = new Vector3f();
            int k = 0;
            for (float z : new float[]{prev, fz}) for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
                c[k] = invView.transformPosition(new Vector3f(sx * z * tanX, sy * z * tanY, -z));
                ctr.add(c[k++]);
            }
            ctr.div(8f);
            float r = 0f;
            for (Vector3f v : c) r = Math.max(r, v.distance(ctr));
            r = (float) Math.ceil(r * 16f) / 16f;                       // stable radius = stable texel size
            Vector3f lc = lightView.transformPosition(ctr, new Vector3f());
            float texel = 2f * r / size;
            lc.x = (float) Math.floor(lc.x / texel) * texel;            // texel snapping
            lc.y = (float) Math.floor(lc.y / texel) * texel;
            Matrix4f ortho = new Matrix4f().ortho(lc.x - r, lc.x + r, lc.y - r, lc.y + r, -(lc.z + r + CASTER_EXTENT), -(lc.z - r));
            lv[i] = lightView; lp[i] = ortho; cc[i] = ctr;
            vp[i] = new Matrix4f(ortho).mul(lightView);
            far[i] = fz; rad[i] = r;
            prev = fz;
        }

        var cp = mc.gameRenderer.getMainCamera().getPosition();
        LevelRendererAccessor lr = (LevelRendererAccessor) mc.levelRenderer;
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.colorMask(false, false, false, false);
            for (int i = 0; i < n; i++) {
                RenderTarget t = target(i, size);
                t.setClearColor(1f, 1f, 1f, 1f);
                t.clear(Minecraft.ON_OSX);
                t.bindWrite(true);
                lr.ufplus$renderSectionLayer(RenderType.solid(), cp.x, cp.y, cp.z, lv[i], lp[i]);
                lr.ufplus$renderSectionLayer(RenderType.cutoutMipped(), cp.x, cp.y, cp.z, lv[i], lp[i]);
                lr.ufplus$renderSectionLayer(RenderType.cutout(), cp.x, cp.y, cp.z, lv[i], lp[i]);
                entities(mc, partial, cp.x, cp.y, cp.z, lv[i], lp[i], cc[i], rad[i], L);   // player, mobs, items, ...
            }
        } catch (Throwable ex) {
            failed = true; status = "pass FAILED: " + ex;
            System.err.println("[ufplus] CSM shadow pass failed, disabling it: " + ex);
            ex.printStackTrace();
            return false;
        } finally {
            RenderSystem.colorMask(true, true, true, true);
            main.bindWrite(true);
        }
        count = n; res = size; dist = distance; status = "ok";
        log("ok: cascades=" + n + " res=" + size + " dist=" + distance + " L=(" + L.x + "," + L.y + "," + L.z + ") far0=" + far[0] + " rad0=" + rad[0]);
        return true;
    }

    private static MultiBufferSource.BufferSource ebuf;   // own buffer: never flush vanilla's pending batches with the light matrices

    /** Draws entities (incl. the local player, also in first person) into the current cascade. */
    private static void entities(Minecraft mc, float partial, double cx, double cy, double cz, Matrix4f lv, Matrix4f lp, Vector3f ctr, float r, Vector3f L) {
        if (mc.level == null) return;
        if (ebuf == null) ebuf = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 20));
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(lp, VertexSorting.ORTHOGRAPHIC_Z);
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        mv.mul(lv);
        RenderSystem.applyModelViewMatrix();
        try {
            var disp = mc.getEntityRenderDispatcher();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.isInvisible()) continue;
                double ex = Mth.lerp(partial, e.xOld, e.getX()) - cx, ey = Mth.lerp(partial, e.yOld, e.getY()) - cy, ez = Mth.lerp(partial, e.zOld, e.getZ()) - cz;
                Vector3f d = new Vector3f((float) ex, (float) (ey + e.getBbHeight() * 0.5), (float) ez).sub(ctr);
                float along = d.dot(L);
                d.fma(-along, L);                                           // distance from the cascade axis (toward the star)
                if (d.length() > r + 3f || Math.abs(along) > CASTER_EXTENT + r) continue;
                try {
                    disp.render(e, ex, ey, ez, Mth.lerp(partial, e.yRotO, e.getYRot()), partial, new PoseStack(), ebuf, LightTexture.FULL_BRIGHT);
                } catch (Throwable ignored) { }                             // one broken renderer must not kill the block shadows
            }
            ebuf.endBatch();
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }

    /** Hands the maps and matrices to camera_grade. on=false (or no star) -> Csm.x = 0 and the shader returns "lit". */
    static void bind(ShaderInstance s, boolean on, int mainDepthId) {
        int n = on ? count : 0;
        for (int i = 0; i < MAX; i++) {
            s.setSampler("Cas" + i, maps[i] != null ? maps[i].getDepthTextureId() : mainDepthId);
            s.safeGetUniform("CasM" + i).set(vp[i] != null ? vp[i] : new Matrix4f());
        }
        s.safeGetUniform("Csm").set((float) n, (float) res, dist, VIEW ? 1f : 0f);
        s.safeGetUniform("CasFarA").set(far[0], far[1], far[2], far[3]);
        s.safeGetUniform("CasFarB").set(far[4], far[5], 0f, 0f);
        s.safeGetUniform("CasRadA").set(Math.max(rad[0], 1f), Math.max(rad[1], 1f), Math.max(rad[2], 1f), Math.max(rad[3], 1f));
        s.safeGetUniform("CasRadB").set(Math.max(rad[4], 1f), Math.max(rad[5], 1f), 0f, 0f);
    }
}
