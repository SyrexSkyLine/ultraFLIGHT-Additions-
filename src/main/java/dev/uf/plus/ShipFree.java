package dev.uf.plus;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Ship free mode, applied to the result of ExplorerDrive.step(): velocity = nose direction * PhysicsFlags.shipSpeedMps,
 * position advanced by velocity * dt. ultraFLIGHT's types are not on our classpath, so everything is reflective;
 * the first failure switches the feature off for the session (printed once) instead of crashing.
 */
public final class ShipFree {
    private ShipFree() { }
    private static final Map<String, Method> CACHE = new HashMap<>();
    private static boolean broken, said;

    private static Object call(Object o, String name, Object... args) throws ReflectiveOperationException {
        Class<?> c = o.getClass();
        String key = c.getName() + "#" + name + "/" + args.length;
        Method m = CACHE.get(key);
        if (m == null) {
            for (Method mm : c.getMethods()) if (mm.getName().equals(name) && mm.getParameterCount() == args.length) { m = mm; break; }
            if (m == null) throw new NoSuchMethodException(c.getName() + "." + name);
            try { m.setAccessible(true); } catch (Throwable ignored) { }
            CACHE.put(key, m);
        }
        return m.invoke(o, args);
    }

    private static double d(Object o, String name) throws ReflectiveOperationException { return ((Number) call(o, name)).doubleValue(); }

    /** @return the replacement Flight, or null to keep the drive's own result. */
    public static Object apply(Object situation, Object out) {
        if (broken || out == null) return null;
        try {
            Object st = call(call(situation, "flight"), "state");
            Object pos = call(st, "position");
            Object front = call(call(situation, "attitude"), "rotate", call(situation, "forwardCraft"));
            double dt = d(situation, "seconds");
            double fx = d(front, "x"), fy = d(front, "y"), fz = d(front, "z"), len = Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (!(len > 1e-9) || !(dt > 0)) return null;
            double sp = Math.min(PhysicsFlags.shipSpeedMps, PhysicsFlags.capMps);
            double vx = fx / len * sp, vy = fy / len * sp, vz = fz / len * sp;
            Class<?> vc = pos.getClass();
            Constructor<?> v3 = vc.getConstructor(double.class, double.class, double.class);
            Object nv = v3.newInstance(vx, vy, vz);
            Object np = v3.newInstance(d(pos, "x") + vx * dt, d(pos, "y") + vy * dt, d(pos, "z") + vz * dt);
            Object ns = st.getClass().getConstructor(vc, vc).newInstance(np, nv);
            double el = d(out, "elapsedSeconds");
            Object res = out.getClass().getConstructor(st.getClass(), double.class).newInstance(ns, el);
            if (!said) { said = true; System.out.println("[ufplus] ship free mode is live (ExplorerDrive.step patched)"); }
            return res;
        } catch (Throwable t) {
            broken = true;
            System.err.println("[ufplus] ship free mode disabled for this session: " + t);
            return null;
        }
    }
}
