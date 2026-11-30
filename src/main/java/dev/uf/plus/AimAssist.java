package dev.uf.plus;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Middle mouse button while free-flying: locks the sky body nearest to the crosshair (planet, moon or any star ultraFLIGHT draws as a body),
 * turns the view onto it smoothly and caps the speed so the player stops at a safe distance instead of flying through it.
 * Middle button again cancels. Uses the per-frame body list that CelestialSkyRendererMixin already feeds to ShadowData
 * (view-space direction, true angular radius, distance in metres).
 */
final class AimAssist {
    private AimAssist() { }

    private static final double PICK_DEG = 6.0;          // crosshair tolerance (or the body's own disc, whichever is bigger)
    private static final double TURN_PER_TICK = 0.25;    // share of the remaining angle turned each tick
    private static final double TURN_MAX_DEG = 10.0;     // never more than this per tick
    private static final double ARRIVE_SECONDS = 1.5;    // the cap makes the remaining distance last this long at the current speed
    private static String id, name;
    private static double standoff, lastDist;
    private static int lost;

    static boolean active() { return id != null; }

    /** True while the player is flying: free flight (F) or a ship in free mode. */
    static boolean usable(Minecraft mc) {
        return UfPlus.flying || (PhysicsFlags.shipFree && mc.player != null && mc.player.isPassenger());
    }

    /** Lock the body under the crosshair, or cancel the current lock. fromUi = true when called from the on-screen UI / key. */
    static void toggle(boolean fromUi) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !usable(mc)) { say("aim.none"); return; }
        if (id != null) { clear(); say("aim.off"); return; }
        pick();
    }

    static void clear() { id = null; name = null; lost = 0; PhysicsFlags.capMps = Double.MAX_VALUE; }

    private static void say(String key, Object... a) {
        var p = Minecraft.getInstance().player;
        if (p != null) p.displayClientMessage(Component.translatable("ufplus." + key, a), true);
    }

    static void mouse(InputEvent.MouseButton.Pre e) {
        if (e.getButton() != GLFW.GLFW_MOUSE_BUTTON_MIDDLE || e.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || UiOverlay.on || !usable(mc)) return;   // with the on-screen UI the click is handled by UiOverlay
        e.setCanceled(true);                                      // no block pick
        if (id != null) { clear(); say("aim.off"); return; }
        pick();
    }

    private static void pick() {
        ShadowData.Sky best = null; double bestScore = 1e9;
        for (ShadowData.Sky s : ShadowData.snapshot()) {
            double sep = Math.acos(Math.max(-1.0, Math.min(1.0, -s.z())));   // view space: the camera looks along -Z
            double tol = Math.max(Math.toRadians(PICK_DEG), s.ang() * 1.2);
            double score = sep - s.ang();
            if (sep <= tol && score < bestScore) { best = s; bestScore = score; }
        }
        if (best == null) { say("aim.none"); return; }
        UfPlus.Body b = UfPlus.byId(best.id());
        id = best.id(); name = b != null ? b.name : best.id();
        double r = b != null && b.r > 0 ? b.r : best.ang() * best.dist();
        standoff = Math.max(200.0, r * 2.0);
        lost = 0; lastDist = best.dist();
        say("aim.on", name);
    }

    private static ShadowData.Sky find() {
        for (ShadowData.Sky s : ShadowData.snapshot()) if (s.id().equals(id)) return s;
        return null;
    }

    /** Called every tick while free-flying, before the movement is set. Returns the speed cap in blocks per tick. */
    static double tick(LocalPlayer p) {
        double c = tick0(p);
        PhysicsFlags.capMps = c == Double.MAX_VALUE ? Double.MAX_VALUE : c * 20.0;   // the ship drive works in m/s
        return c;
    }

    private static double tick0(LocalPlayer p) {
        if (id == null) return Double.MAX_VALUE;
        ShadowData.Sky s = find();
        if (s == null) { if (++lost > 40) { clear(); say("aim.lost"); } return Double.MAX_VALUE; }
        lost = 0; lastDist = s.dist();
        double yawErr = Math.toDegrees(Math.atan2(s.x(), -s.z()));
        double pitchErr = -Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, s.y()))));
        double dy = Math.max(-TURN_MAX_DEG, Math.min(TURN_MAX_DEG, yawErr * TURN_PER_TICK));
        double dp = Math.max(-TURN_MAX_DEG, Math.min(TURN_MAX_DEG, pitchErr * TURN_PER_TICK));
        p.setYRot((float) (p.getYRot() + dy));
        p.setXRot((float) Math.max(-90.0, Math.min(90.0, p.getXRot() + dp)));
        double remaining = s.dist() - standoff;
        if (remaining <= 0) { String n = name; clear(); say("aim.arrived", n); return 0.0; }
        return remaining / ARRIVE_SECONDS / 20.0;
    }

    static String dist(double m) {
        double ly = 9.4607304725808e15;
        if (m >= 0.1 * ly) return String.format(Locale.ROOT, "%.3f ly", m / ly);
        if (m >= 1.495978707e10) return String.format(Locale.ROOT, "%.2f AU", m / 1.495978707e11);
        if (m >= 1e6) return String.format(Locale.ROOT, "%.0f km", m / 1e3);
        return String.format(Locale.ROOT, "%.0f m", m);
    }

    static void hud(GuiGraphics g, Font font, int x, int y) {
        if (id == null) return;
        String label = Component.translatable("ufplus.aim.target").getString() + "  " + name + "  " + dist(lastDist);
        int w = font.width(label) + 14;
        g.fill(x, y, x + w, y + 18, 0x99080B12);
        g.fill(x, y, x + 2, y + 18, 0xFFE9B456);
        g.drawString(font, label, x + 7, y + 5, 0xFFFFFFFF, false);
    }
}
