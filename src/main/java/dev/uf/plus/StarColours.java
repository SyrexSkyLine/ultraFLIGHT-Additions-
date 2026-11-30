package dev.uf.plus;

/**
 * Background-star colour randomiser. Deterministic per star index (same star = same colour every frame, every session).
 * Mix of blue-white, yellow, orange and untouched stars; UfPlus.starColor (0..1) = how far each star is pulled to its tint.
 * Assumes ARGB colours (vanilla VertexConsumer.setColor(int)); start the game with -Dufplus.starBGR=true if blue and yellow come out swapped.
 */
public final class StarColours {
    private StarColours() { }
    private static final boolean BGR = Boolean.getBoolean("ufplus.starBGR");
    private static final int[] TINT = {0x9DB4FF, 0xFFE08A, 0xFFB070, 0xFFFFFF};   // blue, yellow, orange, keep
    private static final int[] CUM  = {35, 70, 85, 100};                          // percent, cumulative
    private static int[] scratch = new int[0];
    private static int[] lastSrc;
    private static float lastStrength = -1f;

    private static int hash(int i) {
        int h = i * 0x9E3779B1; h ^= h >>> 15; h *= 0x85EBCA6B; h ^= h >>> 13; return h & 0x7FFFFFFF;
    }

    private static int lerp(int a, int b, float t) { return Math.round(a + (b - a) * t); }

    public static int[] apply(int[] src) {
        float s = Math.max(0f, Math.min(1f, UfPlus.starColor));
        if (src == null || s <= 0f) return src;
        if (src == lastSrc && s == lastStrength && scratch.length == src.length) return scratch;
        if (scratch.length != src.length) scratch = new int[src.length];
        for (int i = 0; i < src.length; i++) {
            int pct = hash(i) % 100, k = 0;
            while (pct >= CUM[k]) k++;
            int c = src[i], t = TINT[k];
            if (BGR) t = (t & 0xFF) << 16 | (t & 0xFF00) | (t >> 16 & 0xFF);
            int r = lerp(c >> 16 & 255, t >> 16 & 255, s), g = lerp(c >> 8 & 255, t >> 8 & 255, s), b = lerp(c & 255, t & 255, s);
            scratch[i] = (c & 0xFF000000) | r << 16 | g << 8 | b;
        }
        lastSrc = src; lastStrength = s;
        return scratch;
    }

    // ---- Field.colours(): the method must come from the public interface SkyStars$Field, not from the (non-public) implementing class
    private static java.lang.reflect.Method coloursM;
    private static Class<?> coloursOwner;

    private static java.lang.reflect.Method findIn(Class<?> c) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Class<?> i : k.getInterfaces()) {
                if (i.getName().endsWith("SkyStars$Field")) {
                    try { return i.getMethod("colours"); } catch (NoSuchMethodException ignored) { }
                }
                java.lang.reflect.Method m = findIn(i);
                if (m != null) return m;
            }
        }
        return null;
    }

    /** Called instead of field.colours() inside SkyStars.renderField. */
    public static int[] fieldColours(Object field) {
        try {
            Class<?> c = field.getClass();
            if (coloursM == null || coloursOwner != c) {
                java.lang.reflect.Method m = findIn(c);
                if (m == null) m = c.getMethod("colours");
                try { m.setAccessible(true); } catch (Throwable ignored) { }
                coloursM = m; coloursOwner = c;
            }
            return apply((int[]) coloursM.invoke(field));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[ufplus] cannot read the star field colours", e);
        }
    }
}
