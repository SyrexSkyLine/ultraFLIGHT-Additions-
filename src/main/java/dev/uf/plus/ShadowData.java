package dev.uf.plus;

import dev.spacemakers.ultraflight.physics.SkyBodies;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Collects, once per frame, where every sky body is (view-space direction, true angular radius, distance) straight from
 * ultraFLIGHT's sky renderer, and works out which planets/moons currently stand in front of the star.
 * Fed by CelestialSkyRendererMixin, consumed by UfPlus.render -> camera_grade.fsh.
 */
public final class ShadowData {
    public static final int MAX = 6;                       // must match Occ0..Occ5 in camera_grade.json/.fsh

    record Sky(String id, float x, float y, float z, double ang, double dist, long frame) { }
    record Cand(Sky s, double depth) { }

    static final class Result {
        final float[] star = new float[4];                 // xyz view-space unit dir, w angular radius; all 0 = no star
        final float[][] occ = new float[MAX][4];
        int count;
    }

    private static final Map<String, Sky> seen = new HashMap<>();
    // completed sky frame for AimAssist: filled by note(), published when the next sky frame starts (independent of resolve())
    private static final Map<String, Sky> building = new HashMap<>();
    private static volatile List<Sky> snap = List.of();
    static List<Sky> snapshot() { return snap; }

    // ---- star lock: one star is chosen (nearest by distance) and kept until it disappears or another star is MUCH closer.
    // Its direction is stored in WORLD space and turned into view space with the real camera matrix every frame,
    // so turning the camera cannot move the shadows.
    private static String lockId;
    private static final Vector3f lockW = new Vector3f();
    private static double lockAng, lockDist;
    private static boolean lockHas;
    /** Counts every star (re)lock / teleport snap: UfPlus forgets the screen-detected direction when it changes. */
    static volatile int switches;
    private static int lockMissed;
    private static long lastNs;
    private static final int LOCK_GRACE_FRAMES = 20;       // the locked star may vanish for this many frames before we re-pick
    private static final double SWITCH_RATIO = 0.6;        // another star must be closer than 60% of the locked star's distance to steal the lock
    private static final double SNAP_RAD = Math.toRadians(5.0);   // bigger jump than this = teleport / new star: snap instead of smoothing
    private static final double SMOOTH_S = 0.30;           // time constant of the world-space smoothing (kills sky-matrix vs camera-matrix jitter)

    private static Matrix4f sky;
    private static long frameNo;
    private static long lastLog;

    /** Called at the start of CelestialSkyRenderer.render(Matrix4f): remembers the sky model-view and starts a new frame. */
    public static void beginSky(Matrix4f m) {
        sky = new Matrix4f(m);
        snap = new ArrayList<>(building.values());
        building.clear();
        frameNo++;
    }

    /** Called with every Appearance ultraFLIGHT computes for a body this frame. */
    public static void note(SkyBodies.Appearance a) {
        if (a == null || sky == null) return;
        var d = a.direction();
        if (d == null) return;
        double dist = a.distanceMeters(), ang = a.angularRadiusRadians();   // TRUE angular radius (not the "distant planet" boost)
        if (!(dist > 0) || !(ang > 0) || a.id() == null) return;
        Vector3f v = sky.transformDirection((float) d.x(), (float) d.y(), (float) d.z(), new Vector3f());
        if (v.lengthSquared() < 1e-12f) return;
        v.normalize();
        Sky sk = new Sky(a.id(), v.x, v.y, v.z, ang, dist, frameNo);
        seen.put(a.id(), sk);
        building.put(a.id(), sk);
    }

    private static boolean isStar(String id) {
        UfPlus.Body b = UfPlus.byId(id);
        return b != null && b.star;       // from ultraFLIGHT's own catalog (procedural systems too), solar_system.json only as a fallback
    }

    /** Picks the star and up to maxOcc planets that overlap it in the sky within maxStarDist metres of it. */
    static Result resolve(int maxOcc, double maxStarDist) {
        Result r = new Result();
        UfPlus.loadBodies();
        long nowNs = System.nanoTime();
        double dt = lastNs == 0 ? 0.016 : Math.min(0.2, (nowNs - lastNs) / 1e9);
        lastNs = nowNs;

        Sky cur = null, nearest = null;
        if (lockId != null) { Sky l = seen.get(lockId); if (l != null && l.frame() == frameNo) cur = l; }
        Sky nearAny = null;
        for (Sky s : seen.values()) {
            if (s.frame() == frameNo && (nearAny == null || s.dist() < nearAny.dist())) nearAny = s;   // nearest body of any kind: tells Planet info which system we are in
            if (s.frame() != frameNo || !isStar(s.id())) continue;
            if (nearest == null || s.dist() < nearest.dist()) nearest = s;          // NEAREST star (by distance), not the biggest in the sky
        }
        boolean sw = false;
        if (nearest != null) {
            if (lockId == null) sw = true;
            else if (cur == null) { if (++lockMissed > LOCK_GRACE_FRAMES) sw = true; }
            else { lockMissed = 0; if (nearest != cur && nearest.dist() < cur.dist() * SWITCH_RATIO) sw = true; }
        }
        if (sw) { lockId = nearest.id(); cur = nearest; lockMissed = 0; lockHas = false; switches++; }

        Matrix4f view = UfPlus.viewMatrix();                 // the SAME rotation the grade shader / CSM use
        if (cur != null) {
            Vector3f w = new Matrix4f(view).invert().transformDirection(new Vector3f(cur.x(), cur.y(), cur.z())).normalize();
            if (!lockHas || w.angle(lockW) > SNAP_RAD) { if (lockHas) switches++; lockW.set(w); }
            else lockW.lerp(w, (float) (1.0 - Math.exp(-dt / SMOOTH_S))).normalize();
            lockHas = true; lockAng = cur.ang(); lockDist = cur.dist();
        }
        Sky star = null;
        if (lockHas && lockId != null && lockMissed <= LOCK_GRACE_FRAMES) {
            Vector3f v = view.transformDirection(new Vector3f(lockW), new Vector3f()).normalize();
            star = new Sky(lockId, v.x, v.y, v.z, lockAng, lockDist, frameNo);
        }
        if (star != null) {
            r.star[0] = star.x(); r.star[1] = star.y(); r.star[2] = star.z(); r.star[3] = (float) star.ang();
            if (maxOcc > 0 && cur != null) {   // cur = the locked star as the sky renderer reports it this frame (same frame as the planets)
                List<Cand> cand = new ArrayList<>();
                Sky ref = cur;
                // the planets come from the sky matrix, the star output from the camera matrix: keep their RELATIVE geometry by rotating with the difference
                Quaternionf fix = new Quaternionf().rotationTo(new Vector3f(ref.x(), ref.y(), ref.z()), new Vector3f(star.x(), star.y(), star.z()));
                double px = ref.x() * ref.dist(), py = ref.y() * ref.dist(), pz = ref.z() * ref.dist();
                for (Sky s : seen.values()) {
                    if (s.id().equals(star.id()) || s.frame() != frameNo || isStar(s.id())) continue;
                    if (s.dist() >= ref.dist()) continue;                      // only bodies in front of the star cast its shadow
                    double dot = s.x() * ref.x() + s.y() * ref.y() + s.z() * ref.z();
                    double cx = s.y() * ref.z() - s.z() * ref.y(), cy = s.z() * ref.x() - s.x() * ref.z(), cz = s.x() * ref.y() - s.y() * ref.x();
                    double sep = Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), dot);
                    double depth = s.ang() + ref.ang() - sep;
                    if (depth <= 0) continue;                                   // not overlapping the star right now
                    double dx = s.x() * s.dist() - px, dy = s.y() * s.dist() - py, dz = s.z() * s.dist() - pz;
                    if (Math.sqrt(dx * dx + dy * dy + dz * dz) > maxStarDist) continue;   // too far from the star: casts no shadow
                    cand.add(new Cand(s, depth));
                }
                cand.sort((a, b) -> Double.compare(b.depth(), a.depth()));
                int n = Math.min(Math.min(maxOcc, MAX), cand.size());
                for (int i = 0; i < n; i++) {
                    Sky s = cand.get(i).s();
                    Vector3f o = fix.transform(new Vector3f(s.x(), s.y(), s.z()));
                    r.occ[i][0] = o.x; r.occ[i][1] = o.y; r.occ[i][2] = o.z; r.occ[i][3] = (float) s.ang();
                }
                r.count = n;
            }
        }
        if (System.getProperty("ufplus.debug") != null && System.currentTimeMillis() - lastLog > 3000) {
            lastLog = System.currentTimeMillis();
            System.out.println("[ufplus] shadows: bodies=" + seen.size() + " star=" + (star == null ? "none" : star.id() + " ang=" + star.ang()) + " occluders=" + r.count);
        }
        if (nearAny != null) UfPlus.nearestId = nearAny.id();
        Music.locationTick(seen.values(), frameNo);
        seen.clear();
        return r;
    }
}
