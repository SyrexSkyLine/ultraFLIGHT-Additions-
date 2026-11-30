package dev.uf.plus;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Live access to ultraFLIGHT's body catalog, so "Planet info" works for ANY system the player is in, including procedurally generated ones.
 * The catalog instance is handed over by SkyBodiesCatalogMixin (every SkyBodies.appearanceOf call carries it as its first argument).
 * ultraFLIGHT's types are not on our compile classpath, so everything is read reflectively: CelestialBodyCatalog.bodies() / isStar(id),
 * CelestialBody.id() / parentId() / radiusMeters() / gravitationalParameterM3S2() / meanOrbitRadiusMeters() / orbitElements() / rotationPeriodSeconds().
 */
public final class BodyCatalog {
    private BodyCatalog() { }

    private static volatile Object catalog;
    private static volatile int version;

    /** Called from the mixin on every appearanceOf call: a cheap identity check, the list is rebuilt only when the catalog object changes. */
    public static void offer(Object c) {
        if (c != null && c != catalog) { catalog = c; version++; }
    }

    static int version() { return version; }
    static boolean has() { return catalog != null; }

    private static final Map<String, Method> CACHE = new HashMap<>();

    private static Object call(Object o, String name, Object... args) {
        if (o == null) return null;
        try {
            Class<?> c = o.getClass();
            String key = c.getName() + "#" + name + "/" + args.length;
            Method m = CACHE.get(key);
            if (m == null) {
                for (Method mm : c.getMethods()) if (mm.getName().equals(name) && mm.getParameterCount() == args.length) { m = mm; break; }
                if (m == null) return null;
                try { m.setAccessible(true); } catch (Throwable ignored) { }
                CACHE.put(key, m);
            }
            return m.invoke(o, args);
        } catch (Throwable t) { return null; }
    }

    private static double num(Object o, double def) { return o instanceof Number n ? n.doubleValue() : def; }

    /** Reads every body of the current catalog (all systems it knows). Empty list when no catalog has been seen yet. */
    static List<UfPlus.Body> read() {
        List<UfPlus.Body> out = new ArrayList<>();
        Object cat = catalog;
        if (cat == null) return out;
        Object col = call(cat, "bodies");
        if (!(col instanceof Collection<?> c)) return out;
        for (Object o : c) {
            try {
                Object id = call(o, "id");
                if (!(id instanceof String sid)) continue;
                UfPlus.Body b = new UfPlus.Body();
                b.id = sid;
                Object nm = call(o, "displayName");
                if (!(nm instanceof String)) nm = call(o, "name");
                b.name = nm instanceof String s && !s.isBlank() ? s : sid;
                Object p = call(o, "parentId");
                b.parent = p instanceof String ps && !ps.isBlank() ? ps : null;
                b.r = num(call(o, "radiusMeters"), 0);
                b.gm = num(call(o, "gravitationalParameterM3S2"), 0);
                b.rot = num(call(o, "rotationPeriodSeconds"), 0);
                double a = 0;
                Object el = call(o, "orbitElements");
                if (el != null) a = num(call(el, "semiMajorAxisMeters"), 0);
                if (a <= 0) a = num(call(o, "meanOrbitRadiusMeters"), 0);
                b.a = a;
                Object st = call(cat, "isStar", sid);
                b.star = st instanceof Boolean sb ? sb : b.parent == null;
                if (b.r <= 0 || b.gm <= 0) continue;     // nothing to analyse
                out.add(b);
            } catch (Throwable ignored) { }
        }
        return out;
    }
}
