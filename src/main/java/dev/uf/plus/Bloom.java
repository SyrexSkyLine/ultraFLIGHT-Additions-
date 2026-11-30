package dev.uf.plus;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/**
 * Two extra passes that run before camera_post and hand it a texture each:
 *  - bloom():       CoD-style (Advanced Warfare) bloom: soft-knee prefilter, a chain of 13-tap downsamples, 3x3 tent upsamples (camera_bloom).
 *  - volumetric():  real volumetric light shafts, a ray march through the air tested against the cascaded shadow maps (camera_vol).
 * The old "god rays" in camera_post are screen-space (they only radiate from the star's pixel position); this one really lights the air.
 */
final class Bloom {
    static ShaderInstance bloomShader, volShader;
    private static final int MAX_LEVELS = 7;
    private static final RenderTarget[] down = new RenderTarget[MAX_LEVELS], up = new RenderTarget[MAX_LEVELS];
    private static RenderTarget volT;

    static boolean bloomReady() { return bloomShader != null; }
    static boolean volReady() { return volShader != null; }

    private static void pass(RenderTarget dst, RenderTarget src, RenderTarget hi, float mode, float thr, float knee, float scatter) {
        dst.bindWrite(true);
        ShaderInstance s = bloomShader;
        s.setSampler("Src", src.getColorTextureId());
        s.setSampler("Hi", (hi != null ? hi : src).getColorTextureId());      // bound even when unused: the sampler list stops at the first unbound one
        s.safeGetUniform("BloomP").set(mode, thr, knee, scatter);
        s.safeGetUniform("Texel").set(1f / src.width, 1f / src.height, 0f, 0f);
        UfPlus.quad(s);
    }

    /** Returns the half-resolution bloom texture (linear 0..1), or null when the shader is missing. */
    static RenderTarget bloom(RenderTarget src, int w, int h, float threshold, float knee, float scatter) {
        if (bloomShader == null) return null;
        int n = 1, cw = w / 2, ch = h / 2;
        while (n < MAX_LEVELS && Math.min(cw / 2, ch / 2) >= 4) { n++; cw /= 2; ch /= 2; }
        int lw = w, lh = h;
        for (int i = 0; i < n; i++) {
            lw = Math.max(1, lw / 2); lh = Math.max(1, lh / 2);
            down[i] = UfPlus.fit(down[i], lw, lh, true, false);
            up[i] = UfPlus.fit(up[i], lw, lh, true, false);
        }
        pass(down[0], src, null, 0f, threshold, knee, 0f);                       // prefilter (threshold + firefly-safe weights) + first downsample
        for (int i = 1; i < n; i++) pass(down[i], down[i - 1], null, 1f, 0f, 0f, 0f);
        if (n == 1) return down[0];
        RenderTarget low = down[n - 1];
        for (int i = n - 2; i >= 0; i--) {                                      // upsample: tent-filter the smaller level and blend it into the bigger one
            pass(up[i], low, down[i], 2f, 0f, 0f, scatter);
            low = up[i];
        }
        return up[0];
    }

    /** Returns the half-resolution scattering texture, or null when it cannot run (no shader, no cascades, no star direction). */
    static RenderTarget volumetric(RenderTarget main, int w, int h, Matrix4f proj, Matrix4f view, float[] star, boolean csmOn,
                                   float density, float aniso, float intensity) {
        if (volShader == null || !csmOn || star[3] <= 0f || star[0] * star[0] + star[1] * star[1] + star[2] * star[2] < 0.25f) return null;
        volT = UfPlus.fit(volT, Math.max(1, w / 2), Math.max(1, h / 2), true, false);
        volT.bindWrite(true);
        ShaderInstance s = volShader;
        s.setSampler("Depth", main.getDepthTextureId());
        Csm.bind(s, true, main.getDepthTextureId());                              // Cas0..5, CasM0..5, Csm, CasFar*, CasRad*
        s.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
        s.safeGetUniform("View").set(view);
        s.safeGetUniform("Star").set(star[0], star[1], star[2], star[3]);
        s.safeGetUniform("VolR").set(density, aniso, 24f, intensity);
        UfPlus.quad(s);
        return volT;
    }
}
