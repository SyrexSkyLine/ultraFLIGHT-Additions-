package dev.uf.plus;

/** Public door to the package-private Csm for the mixins (they live in dev.uf.plus.mixin). */
public final class CsmAccess {
    private CsmAccess() { }
    public static boolean wideKeep(double cx, double cy, double cz) { return Csm.wideKeep(cx, cy, cz); }
}
