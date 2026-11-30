package dev.uf.plus;

import java.util.*;
import java.util.regex.*;

/**
 * Parser for SpaceEngine lens configs: "flares" and "ghosts" (sprite lists) and "pseudo" (screen-space lens).
 * No Minecraft dependencies on purpose, so it can be unit-tested on its own.
 *
 * Flare line:  Flare { (r, g, b)  brightC brightE  scaleC scaleE  aspect  position  angleC angleE  chroma  ( x y w h ) }
 *   C = value when the star is at the screen centre, E = value when it is at the screen edge (we interpolate between them).
 *   aspect = height / width of the sprite, position = along the star -> screen-centre axis (0 star, 1 centre, 2 mirrored).
 */
final class SeCfg {
    static final class Sprite {
        float r, g, b, bc, be, sc, se, aspect, pos, ac, ae, chroma, x, y, w, h;
    }

    static final class Sprites {
        String texture = "";                 // normalised: lower case, no extension
        float scaleAll = 1f, brightAll = 1f;
        final List<Sprite> list = new ArrayList<>();
    }

    static final class Pseudo {
        String rays, color, dirt;            // normalised texture names, null = not used
        int ghostsCount = 3;
        float ghostsDispersal = 0.35f, ghostsBright = 0.007f, ghostsBlur = 1f;
        float haloRadius = 0.75f, haloBright = 0.005f, haloBlur = 2f;
        float dirtBright = 0.05f, dirtDispersal = 3.5f, chromaticism = 2.2f;
    }

    private static final Pattern NUM = Pattern.compile("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?");

    /** "Duality.*" / "lenscolor_harb.png" -> "duality" / "lenscolor_harb" (resource paths must be lower case). */
    static String norm(String s) {
        s = s.trim();
        if (s.startsWith("\"")) s = s.substring(1);
        int q = s.indexOf('"');
        if (q >= 0) s = s.substring(0, q);
        int dot = s.lastIndexOf('.');
        if (dot > 0) s = s.substring(0, dot);
        return s.toLowerCase(Locale.ROOT);
    }

    private static String strip(String line) {
        int c = line.indexOf("//");
        return (c >= 0 ? line.substring(0, c) : line).trim();
    }

    private static float f(String s, float def) {
        try { return Float.parseFloat(s.trim()); } catch (Exception e) { return def; }
    }

    static Sprites parseSprites(String text) {
        Sprites out = new Sprites();
        for (String raw : text.split("\\R")) {
            String line = strip(raw);
            if (line.isEmpty()) continue;
            if (line.startsWith("Flare")) {
                int br = line.indexOf('{');
                if (br < 0) continue;
                Matcher m = NUM.matcher(line.substring(br + 1));
                float[] v = new float[16];
                int n = 0;
                while (m.find() && n < 16) v[n++] = Float.parseFloat(m.group());
                if (n < 16) continue;      // malformed line: skip it instead of killing the whole preset
                Sprite s = new Sprite();
                s.r = v[0]; s.g = v[1]; s.b = v[2];
                s.bc = v[3]; s.be = v[4]; s.sc = v[5]; s.se = v[6];
                s.aspect = v[7]; s.pos = v[8]; s.ac = v[9]; s.ae = v[10]; s.chroma = v[11];
                s.x = v[12]; s.y = v[13]; s.w = v[14]; s.h = v[15];
                out.list.add(s);
                continue;
            }
            String[] kv = line.split("\\s+", 2);
            if (kv.length < 2) continue;
            switch (kv[0]) {
                case "ScaleAll" -> out.scaleAll = f(kv[1], 1f);
                case "BrightAll" -> out.brightAll = f(kv[1], 1f);
                case "Texture" -> out.texture = norm(kv[1]);
                default -> { }
            }
        }
        return out;
    }

    static Pseudo parsePseudo(String text) {
        Pseudo p = new Pseudo();
        for (String raw : text.split("\\R")) {
            String line = strip(raw);
            if (line.isEmpty()) continue;
            String[] kv = line.split("\\s+", 2);
            if (kv.length < 2) continue;
            String v = kv[1];
            switch (kv[0]) {
                case "RaysTexture" -> p.rays = norm(v);
                case "ColorTexture" -> p.color = norm(v);
                case "DirtTexture" -> p.dirt = norm(v);
                case "GhostsCount" -> p.ghostsCount = (int) f(v, 3);
                case "GhostsDispersal" -> p.ghostsDispersal = f(v, p.ghostsDispersal);
                case "GhostsBright" -> p.ghostsBright = f(v, p.ghostsBright);
                case "GhostsBlur" -> p.ghostsBlur = f(v, p.ghostsBlur);
                case "HaloRadius", "HaloWidth" -> p.haloRadius = f(v, p.haloRadius);
                case "HaloBright" -> p.haloBright = f(v, p.haloBright);
                case "HaloBlur" -> p.haloBlur = f(v, p.haloBlur);
                case "DirtBright" -> p.dirtBright = f(v, p.dirtBright);
                case "DirtDispersal" -> p.dirtDispersal = f(v, p.dirtDispersal);
                case "Chromaticism" -> p.chromaticism = f(v, p.chromaticism);
                default -> { }
            }
        }
        return p;
    }
}
