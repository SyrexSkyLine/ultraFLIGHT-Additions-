package dev.uf.plus;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Temporal anti-aliasing.
 *  - GameRendererJitterMixin shifts the world projection by a sub-pixel Halton offset (jx, jy in NDC) every frame.
 *  - resolve() runs at AFTER_LEVEL on the main target: reprojects last frame's result from depth + camera motion
 *    (camera-relative world, so the double-precision camera delta is applied on the CPU), clamps it to the local colour box and blends.
 *    The result is copied back into the main target, so bright pass / flares / grade / post all see the resolved picture.
 * Known limits: entities and the hand are not given their own motion vectors (the clamp hides most of it); the hand is drawn after
 * AFTER_LEVEL, so it must not be jittered (the mixin takes care of that).
 */
public final class Taa {
    public static ShaderInstance shader;
    public static float jx, jy;                  // jitter of the frame that is being rendered, NDC units

    private static final RenderTarget[] hist = new RenderTarget[2];
    private static int read;                     // index of the target that holds the last resolved frame
    private static boolean valid;
    private static int frame, lastW, lastH;
    private static final Matrix4f prevView = new Matrix4f(), prevProj0 = new Matrix4f();
    private static double px, py, pz;

    /** TAA is running this frame (all shaders loaded and the option is on). */
    public static boolean on() { return UfPlus.taaOn && shader != null && UfPlus.coreReady(); }

    /** Read by the projection mixin. */
    public static boolean jitterOn() { return on() && UfPlus.taaJitter > 0.001f; }

    static float halton(int i, int b) {
        float f = 1f, r = 0f;
        while (i > 0) { f /= b; r += f * (i % b); i /= b; }
        return r;
    }

    static void nextJitter(int w, int h) {
        frame = frame % 16 + 1;
        float s = UfPlus.taaJitter;
        jx = (halton(frame, 2) - 0.5f) * 2f / w * s;
        jy = (halton(frame, 3) - 0.5f) * 2f / h * s;
    }

    /** TAA off: forget the history and stop jittering. */
    static void reset() { valid = false; jx = 0f; jy = 0f; frame = 0; }

    static void resolve(RenderTarget main, int w, int h, Matrix4f proj, Matrix4f view, Vec3 cam) {
        boolean resized = w != lastW || h != lastH;
        lastW = w; lastH = h;
        hist[0] = UfPlus.fit(hist[0], w, h, true, false);
        hist[1] = UfPlus.fit(hist[1], w, h, true, false);
        if (resized) valid = false;

        Matrix4f unj = new Matrix4f().translation(-jx, -jy, 0f).mul(proj);   // this frame's projection without the jitter
        double dx = cam.x - px, dy = cam.y - py, dz = cam.z - pz;
        boolean far = dx * dx + dy * dy + dz * dz > 64.0 * 64.0;              // teleport / floating-origin rebase: the history is meaningless
        boolean ok = valid && !far;

        RenderTarget out = hist[1 - read];
        out.bindWrite(true);
        ShaderInstance s = shader;
        s.setSampler("Cur", main.getColorTextureId());
        s.setSampler("Hist", hist[read].getColorTextureId());
        s.setSampler("Depth", main.getDepthTextureId());
        s.safeGetUniform("InvProj").set(new Matrix4f(proj).invert());
        s.safeGetUniform("Proj0").set(unj);
        s.safeGetUniform("InvView").set(new Matrix4f(view).invert());
        s.safeGetUniform("PrevView").set(prevView);
        s.safeGetUniform("PrevProj0").set(prevProj0);
        s.safeGetUniform("CamDelta").set((float) dx, (float) dy, (float) dz, ok ? 1f : 0f);
        s.safeGetUniform("TaaP").set(UfPlus.taaFeedback, UfPlus.taaFeedback * 0.75f, UfPlus.taaSharpen, 2f);
        s.safeGetUniform("Screen").set((float) w, (float) h, 0f, 0f);
        UfPlus.quad(s);

        // copy the resolved frame back into the main target
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, out.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(true);

        read = 1 - read;
        valid = true;
        prevView.set(view);
        prevProj0.set(unj);
        px = cam.x; py = cam.y; pz = cam.z;
        nextJitter(w, h);
    }
}
