package dev.uf.plus;

import static dev.uf.plus.UfPlus.*;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.lwjgl.glfw.GLFW;

/**
 * SpaceEngine-style on-screen UI (toggle: "Toggle on-screen UI" key). The mouse is released, so the cursor is free and the player can keep flying;
 * hold the RIGHT button to grab the mouse and steer the camera, release it to get the cursor back where it was.
 * Bottom right: camera squares. Bottom left: ship / physics squares. Left click on a square runs it, hover shows the text.
 * Middle button = aim assist (handled here while the UI is on, by AimAssist otherwise).
 */
final class UiOverlay {
    private UiOverlay() { }

    static boolean on, looking;
    private static double saveX, saveY;
    private static final int S = 22, GAP = 3;

    private record Btn(String[] ic, Supplier<String> tip, BooleanSupplier lit, Runnable act) { }

    // ---------------------------------------------------------------- 11x11 pixel icons ('#' = pixel)
    private static final String[] I_CAM = {"...........","...####....","###########","#.........#","#...###...#","#..#...#..#","#..#...#..#","#...###...#","#.........#","###########","..........."};
    private static final String[] I_PRE = {"...........",".#########.","....###....","....###....","...........",".#########.","......###..","......###..","...........",".#########.","..###......"};
    private static final String[] I_RAY = {".....#.....",".#...#...#.","..#..#..#..","...#.#.#...","....###....","###########","....###....","...#.#.#...","..#..#..#..",".#...#...#.",".....#....."};
    private static final String[] I_FLR = {"...#####...",".##.....##.",".#.......#.","#...###...#","#..#####..#","#..#####..#","#..#####..#","#...###...#",".#.......#.",".##.....##.","...#####..."};
    private static final String[] I_SHD = {"...#####...",".####...##.",".####....#.","#####.....#","#####.....#","#####.....#","#####.....#","#####.....#",".####....#.",".####...##.","...#####..."};
    private static final String[] I_AEX = {".....#.....","....#.#....","....#.#....","...#...#...","...#...#...","..#######..","..#.....#..",".#.......#.",".#.......#.","#.........#","#.........#"};
    private static final String[] I_TAA = {"########...","#......#...","#......#...","#..########","#..#...#..#","#..#...#..#","#..#...#..#","########..#","...#......#","...#......#","...########"};
    private static final String[] I_SET = {"....###....",".#..###..#.","..#######..","...#...#...","###.....###","###.....###","###.....###","...#...#...","..#######..",".#..###..#.","....###...."};
    private static final String[] I_FLY = {".....#.....","....###....","...#####...","..#######..",".....#.....",".....#.....",".....#.....",".....#.....","....#.#....","...#...#...","..........."};
    private static final String[] I_SHP = {".....#.....","....###....","....###....","...#####...","...#####...","...#####...","..#######..",".###.#.###.",".##..#..##.","....###....","....#.#...."};
    private static final String[] I_INR = {"...........","...........",".......###.","...#..#####","......#####",".#....#####","......#####","...#...###.","...........","...........","..........."};
    private static final String[] I_AIM = {"....###....","..##.#.##..",".#...#...#.",".#...#...#.",".#...#...#.","##.#####.##",".#...#...#.",".#...#...#.","..##.#.##..","....###....","..........."};
    private static final String[] I_SPD = {"...........","##..##.....",".##..##....","..##..##...","...##..##..","....##..##.","...##..##..","..##..##...",".##..##....","##..##.....","..........."};

    private static void icon(GuiGraphics g, String[] ic, int x, int y, int col) {
        for (int r = 0; r < ic.length; r++) {
            String row = ic[r];
            for (int c = 0; c < row.length(); ) {
                if (row.charAt(c) != '#') { c++; continue; }
                int e = c; while (e < row.length() && row.charAt(e) == '#') e++;
                g.fill(x + c, y + r, x + e, y + r + 1, col);
                c = e;
            }
        }
    }


    private static String tr(String k) { return T("ui." + k).getString(); }

    private static final double C = 299_792_458.0, LY = LY_M;
    private static final double[] SPEEDS = {125.0 / 3.6, 1e3, 1e5, 1e7, C, 1e3 * C, LY, 256 * LY};

    private static void cycleSpeed() {
        double cur = flying ? speed * 20.0 : PhysicsFlags.shipSpeedMps, next = SPEEDS[0];
        for (double s : SPEEDS) if (s > cur * 1.01) { next = s; break; }
        if (flying) speed = next / 20.0; else PhysicsFlags.shipSpeedMps = next;
    }

    private static void toggleFly() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        flying = !flying;
        if (!flying) { stopFly(p); AimAssist.clear(); }
        msg(T("msg.fly", T(flying ? "on" : "off")));
    }

    private static final List<Btn> CAMERA = List.of(
        new Btn(I_CAM, () -> tr("cam") + ": " + MODES.get(mode), () -> mode != 0, () -> { mode = (mode + 1) % MODES.size(); save(); }),
        new Btn(I_PRE, () -> tr("preset") + ": " + PROFILES.get(Math.floorMod(profile, PROFILES.size())).name(), () -> profile != 0,
            () -> { applyProfile((Math.floorMod(profile, PROFILES.size()) + 1) % PROFILES.size()); save(); }),
        new Btn(I_RAY, () -> tr("ray"), () -> raysOn, () -> { raysOn = !raysOn; save(); }),
        new Btn(I_FLR, () -> tr("flare"), () -> flare, () -> { flare = !flare; save(); }),
        new Btn(I_SHD, () -> tr("shadow"), () -> shadowMode != 0, () -> { shadowMode = shadowMode == 0 ? SHADOW_CSM : 0; save(); }),
        new Btn(I_AEX, () -> tr("auto"), () -> auto, () -> { auto = !auto; save(); }),
        new Btn(I_TAA, () -> tr("taa"), () -> taaOn, () -> { taaOn = !taaOn; save(); }),
        new Btn(I_SET, () -> tr("menu"), () -> false, () -> Minecraft.getInstance().setScreen(guiStyle < 0 ? new SeGui.StyleScreen() : new SeGui(0))));

    private static final List<Btn> SHIP = List.of(
        new Btn(I_FLY, () -> tr("fly"), () -> flying, UiOverlay::toggleFly),
        new Btn(I_SHP, () -> tr("ship"), () -> PhysicsFlags.shipFree, () -> { PhysicsFlags.shipFree = !PhysicsFlags.shipFree; msg(T("ship.mode", T(PhysicsFlags.shipFree ? "on" : "off"))); }),
        new Btn(I_INR, () -> tr("inertia"), () -> inertiaOff, () -> { inertiaOff = !inertiaOff; save(); }),
        new Btn(I_AIM, () -> tr("aim"), AimAssist::active, () -> AimAssist.toggle(true)),
        new Btn(I_SPD, () -> tr("speed") + ": " + formatSpeed((flying ? speed : PhysicsFlags.shipSpeedMps / 20.0)), () -> false, UiOverlay::cycleSpeed));

    // ---------------------------------------------------------------- layout (GUI-scaled pixels)
    private static int gw() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
    private static int gh() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }
    private static int bx(boolean right, int i, int n) { return right ? gw() - 10 - (n - i) * (S + GAP) + GAP : 10 + i * (S + GAP); }
    private static int by(boolean right) { return right ? gh() - 34 : gh() - 92; }

    // ---------------------------------------------------------------- control
    static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) return;
        on = !on;
        if (on) mc.mouseHandler.releaseMouse();
        else { looking = false; mc.mouseHandler.grabMouse(); }
    }

    /** Every tick: a closed menu screen re-grabs the mouse in vanilla; while the UI is on and we are not steering, let go again. */
    static void tick(Minecraft mc) {
        if (!on || mc.screen != null || mc.player == null) return;
        if (looking && (!mc.mouseHandler.isMouseGrabbed()
            || GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) != GLFW.GLFW_PRESS)) {   // focus lost / button released outside the window
            looking = false;
            mc.mouseHandler.releaseMouse();
            GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), saveX, saveY);
        }
        if (!looking && mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();
    }

    static void mouse(InputEvent.MouseButton.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.screen != null || mc.player == null) return;
        int b = e.getButton(), a = e.getAction();
        if (looking) {
            if (b == GLFW.GLFW_MOUSE_BUTTON_RIGHT && a == GLFW.GLFW_RELEASE) {
                e.setCanceled(true);
                looking = false;
                mc.mouseHandler.releaseMouse();
                GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), saveX, saveY);
            }
            return;
        }
        e.setCanceled(true);                       // free cursor: a click must never grab the mouse back
        if (a != GLFW.GLFW_PRESS) return;
        if (b == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            saveX = mc.mouseHandler.xpos(); saveY = mc.mouseHandler.ypos();
            looking = true;
            mc.mouseHandler.grabMouse();
        } else if (b == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) AimAssist.toggle(true);
        else if (b == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            Btn hit = hit(mc, CAMERA, true);
            if (hit == null) hit = hit(mc, SHIP, false);
            if (hit != null) hit.act().run();
        }
    }

    private static double guiX(Minecraft mc) { return mc.mouseHandler.xpos() * gw() / (double) mc.getWindow().getScreenWidth(); }
    private static double guiY(Minecraft mc) { return mc.mouseHandler.ypos() * gh() / (double) mc.getWindow().getScreenHeight(); }

    private static Btn hit(Minecraft mc, List<Btn> l, boolean right) {
        double mx = guiX(mc), my = guiY(mc);
        for (int i = 0; i < l.size(); i++) {
            int x = bx(right, i, l.size()), y = by(right);
            if (mx >= x && mx < x + S && my >= y && my < y + S) return l.get(i);
        }
        return null;
    }

    // ---------------------------------------------------------------- drawing
    private static Btn drawGroup(GuiGraphics g, Font f, List<Btn> l, boolean right, double mx, double my, String title) {
        Btn hover = null;
        int y = by(right);
        int x0 = bx(right, 0, l.size());
        g.drawString(f, title, x0, y - 11, 0xFF8AB4D0, false);
        for (int i = 0; i < l.size(); i++) {
            Btn b = l.get(i);
            int x = bx(right, i, l.size());
            boolean hv = mx >= x && mx < x + S && my >= y && my < y + S, lit = b.lit().getAsBoolean();
            if (hv) hover = b;
            g.fill(x, y, x + S, y + S, lit ? 0xCC1E4A6E : 0x99080B12);
            int bc = hv ? 0xFFFFFFFF : lit ? 0xFF56B4E9 : 0x66FFFFFF;
            g.fill(x, y, x + S, y + 1, bc); g.fill(x, y + S - 1, x + S, y + S, bc);
            g.fill(x, y, x + 1, y + S, bc); g.fill(x + S - 1, y, x + S, y + S, bc);
            icon(g, b.ic(), x + (S - 11) / 2, y + (S - 11) / 2, lit || hv ? 0xFFFFFFFF : 0xFFB8C4D0);
        }
        return hover;
    }

    static void render(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        GuiGraphics g = e.getGuiGraphics();
        Font f = mc.font;
        double mx = looking ? -1 : guiX(mc), my = looking ? -1 : guiY(mc);
        Btn h1 = drawGroup(g, f, CAMERA, true, mx, my, tr("camgroup"));
        Btn h2 = drawGroup(g, f, SHIP, false, mx, my, tr("shipgroup"));
        Btn h = h1 != null ? h1 : h2;
        if (h != null) {
            String t = h.tip().get();
            if (!t.contains(":") && !h.tip().equals(CAMERA.get(CAMERA.size() - 1).tip())) t += ": " + T(h.lit().getAsBoolean() ? "on" : "off").getString();
            int w = f.width(t) + 8, x = (int) Math.min(gw() - w - 4, Math.max(4, mx + 10)), y = (int) my - 18;
            g.fill(x, y, x + w, y + 14, 0xDD080B12);
            g.drawString(f, t, x + 4, y + 3, 0xFFFFFFFF, false);
        }
    }
}
