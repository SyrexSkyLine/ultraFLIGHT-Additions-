package dev.uf.plus;

/**
 * Turns the "Space & light" sliders into real brightness changes inside ultraFLIGHT's sky.
 * Used by the mixins in dev.uf.plus.mixin (SkyBrightnessMixin, SkyStarsBrightnessMixin, AuroraBrightnessMixin).
 * No Minecraft dependencies. Every default (slider 1.0 / limit 6) gives gain 1.0, so the sky is untouched until a slider moves.
 *
 *  - planets:  "Light from planets" x a sensitivity from the planets limit (10^(0.08*(mag-6)), at most x4).
 *              Below 1 it dims the disc colour; above 1 it raises the display gain of bodies drawn as a surface picture.
 *  - self-lum: "Self-luminosity" -> the system's own stars (Sun disc opacity + glare). Applied ONCE per effect, not on colour too.
 *  - stars:    background star field. Gain 10^(0.18*(limit-6)): one magnitude of limit = one magnitude of sensitivity
 *              (the field encodes brightness as 255*10^(-0.18*(m-1)), so this is exactly a shift in magnitude).
 *              Stars that fall under the field's own draw threshold simply disappear, no hard cut, so it is continuous around 6.
 *  - backdrop: Milky Way / galaxies / nebulae glow: the mean of the clusters, nebulae, galaxies and deep-space limits.
 *  - aurora:   "Auroras" slider -> alpha of every aurora vertex.
 */
public final class SkyBrightness {
    private SkyBrightness() { }

    static final boolean DEBUG = System.getProperty("ufplus.debug") != null;
    // how many times each hook ran since the last log line: 0 while the sky is drawn = that mixin did not apply
    private static int hPlanet, hPicture, hGlare, hStarDisc, hStars, hBackdrop, hAurora;
    private static long lastLog;
    private static boolean said;

    private static double sat(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    // ---------------------------------------------------------------- planets
    public static double planets() { return sat(UfPlus.planetLight * Math.min(4.0, Math.pow(10.0, 0.08 * (UfPlus.magPlanets - 6.0))), 0.0, 8.0); }
    /** Disc tint colour can only dim (clamped to 255 anyway). */
    public static double planetDim() { hPlanet++; return Math.min(1.0, planets()); }
    /** Bodies drawn as a surface picture (Moon...) take the boost through their display gain, so nothing is applied twice. */
    public static double planetBoost() { hPicture++; return Math.max(1.0, planets()); }

    // ---------------------------------------------------------------- stars of the system
    public static double selfLum() { return sat(UfPlus.selfLum, 0.0, 8.0); }
    /** Sun / catalogue star disc: opacity can only go down. */
    public static double starDisc() { hStarDisc++; return Math.min(1.0, selfLum()); }
    /** Glare strength, scaled once. */
    public static double starGlare() { hGlare++; return selfLum(); }

    // ---------------------------------------------------------------- aurora / backdrop
    public static double aurora() { hAurora++; return sat(UfPlus.auroras, 0.0, 8.0); }

    public static double backdrop() {
        hBackdrop++;
        double m = (UfPlus.magClusters + UfPlus.magNebulae + UfPlus.magGalaxies + UfPlus.magDeep) / 4.0;
        return sat(Math.pow(10.0, 0.10 * (m - 6.0)), 0.0, 3.0);
    }

    // ---------------------------------------------------------------- colour helpers
    /** Scales one 0..255 channel (the low byte of v). */
    public static int ch(int v, double g) { return (int) Math.max(0, Math.min(255, Math.round((v & 255) * g))); }
    /** Scales only the alpha of 0xAARRGGBB. */
    public static int alpha(int argb, double g) {
        if (g == 1.0) return argb;
        return ch(argb >>> 24, g) << 24 | (argb & 0xFFFFFF);
    }

    // ---------------------------------------------------------------- background stars
    public static double starGain() { return sat(Math.pow(10.0, 0.18 * (UfPlus.magStars - 6.0)), 0.0, 100000.0); }

    private static int[] scratch = new int[0];

    /**
     * Per-star brightness (3..255) -> scaled copy. The field's own array is never touched.
     * Called once per sky frame, so it also drives the debug line.
     */
    public static int[] stars(int[] src) {
        tick();
        hStars++;
        double gain = starGain();
        if (src == null || gain == 1.0) return src;
        if (scratch.length != src.length) scratch = new int[src.length];
        for (int i = 0; i < src.length; i++) scratch[i] = (int) Math.min(255.0, src[i] * gain);   // anything that ends up <= 2 is skipped by the field itself
        return scratch;
    }

    // ---- the star field type is not on the compile classpath (only the stubs are), so Field.brightness() is called reflectively, once per frame
    private static java.lang.reflect.Method brightnessM;
    private static Class<?> brightnessOwner;

    private static java.lang.reflect.Method findBrightness(Class<?> c) throws NoSuchMethodException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Class<?> i : k.getInterfaces()) {
                if (i.getName().endsWith("SkyStars$Field")) return i.getMethod("brightness");
                java.lang.reflect.Method m = findBrightnessIn(i);
                if (m != null) return m;
            }
        }
        return c.getMethod("brightness");
    }

    private static java.lang.reflect.Method findBrightnessIn(Class<?> i) throws NoSuchMethodException {
        for (Class<?> j : i.getInterfaces()) {
            if (j.getName().endsWith("SkyStars$Field")) return j.getMethod("brightness");
            java.lang.reflect.Method m = findBrightnessIn(j);
            if (m != null) return m;
        }
        return null;
    }

    /** Called instead of field.brightness() inside SkyStars.renderField: asks the field for its array, then scales it. */
    public static int[] fieldBrightness(Object field) {
        try {
            Class<?> c = field.getClass();
            if (brightnessM == null || brightnessOwner != c) { brightnessM = findBrightness(c); brightnessOwner = c; }
            return stars((int[]) brightnessM.invoke(field));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[ufplus] cannot read the star field brightness", e);
        }
    }

    private static void tick() {
        if (!said) { said = true; System.out.println("[ufplus] sky brightness hooks are live (SkyStarsBrightnessMixin applied)"); }
        if (!DEBUG || System.currentTimeMillis() - lastLog < 3000) return;
        lastLog = System.currentTimeMillis();
        System.out.println(String.format(java.util.Locale.ROOT,
            "[ufplus] sky: planets x%.2f selfLum x%.2f starGain x%.2f backdrop x%.2f aurora x%.2f | hook calls: planetTint=%d pictureGain=%d glare=%d starDisc=%d stars=%d backdrop=%d aurora=%d",
            planets(), selfLum(), starGain(), backdropPeek(), sat(UfPlus.auroras, 0, 8), hPlanet, hPicture, hGlare, hStarDisc, hStars, hBackdrop, hAurora));
        hPlanet = hPicture = hGlare = hStarDisc = hStars = hBackdrop = hAurora = 0;
    }

    private static double backdropPeek() {
        double m = (UfPlus.magClusters + UfPlus.magNebulae + UfPlus.magGalaxies + UfPlus.magDeep) / 4.0;
        return sat(Math.pow(10.0, 0.10 * (m - 6.0)), 0.0, 3.0);
    }
}
