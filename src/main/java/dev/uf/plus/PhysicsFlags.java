package dev.uf.plus;

/** Bridge between the client (UfPlus keys / wheel / aim assist) and the ship drive mixins, which also load on a server. No client classes here. */
public final class PhysicsFlags {
    private PhysicsFlags() { }

    /** Ship "free mode": no ship physics, the ship flies along its nose at shipSpeedMps (mouse wheel sets it). */
    public static volatile boolean shipFree;
    public static volatile double shipSpeedMps = 125.0 / 3.6;
    /** Speed cap set by the aim assist so the ship stops at the target (Double.MAX_VALUE = none). */
    public static volatile double capMps = Double.MAX_VALUE;

    public static boolean inertiaOff() {
        try { return UfPlus.inertiaOff; } catch (Throwable t) { return false; }
    }
}
