package dev.uf.plus;

import java.util.*;

/**
 * Physical estimates for ANY body from radius + GM + orbit, so it also works for procedurally generated planets.
 * Known solar-system bodies use measured reference data; everything else is derived (and flagged "estimated").
 * No Minecraft dependencies on purpose.
 */
final class Planetology {
    static final double G = 6.6743e-11, KB = 1.380649e-23, AMU = 1.66054e-27, SIGMA = 5.670374e-8;
    static final double LSUN = 3.828e26, MSUN = 1.98847e30, MEARTH = 5.9722e24, AU = 1.495978707e11, P_EARTH = 101325.0;

    static final class Info {
        String cls, spectral = "";   // cls is a translation key suffix: ufplus.cls.<cls>
        boolean star, estimated;
        double mass, radius, gravity, vEsc, density;
        double teq = Double.NaN, tSurf = Double.NaN, teff, lum;       // K, K, K, W
        double pressure = -1;                                           // Pa at surface (or 1 bar level for giants); <0 = none/unknown
        double scaleHeight = Double.NaN;                                // m
        String tempLabel = "info.tsurf";
        String atmosphere = "none (trace exosphere)";
        final List<String> elements = new ArrayList<>();
    }

    /** Measured values for the bodies that ship in solar_system.json. */
    record Known(double pressure, double meanK, double albedo, double scaleH, String atmosphere, String elements) { }
    static final Map<String, Known> KNOWN = Map.of(
        "mercury", new Known(5e-10, 440, 0.088, Double.NaN, "none (exosphere: Na, K, O, He)", "Fe 70% (core), O, Si, Mg, S, Ni, Ca, Al"),
        "venus", new Known(9.2e6, 737, 0.76, 15900, "CO2 96.5%, N2 3.5%, SO2 150 ppm", "O 46%, Si 28%, Fe 15%, Mg 5%, S, Ca, Al, Ni"),
        "earth", new Known(101325, 288, 0.306, 8500, "N2 78.1%, O2 20.9%, Ar 0.93%, CO2 0.04%", "Fe 32%, O 30%, Si 15%, Mg 14%, S 3%, Ni 1.8%, Ca 1.5%, Al 1.4%"),
        "moon", new Known(3e-10, 250, 0.11, Double.NaN, "none (exosphere: He, Ne, Ar)", "O 43%, Si 21%, Mg 19%, Fe 10%, Ca 3%, Al 3%"),
        "mars", new Known(636, 210, 0.25, 11100, "CO2 95%, N2 2.8%, Ar 2%, O2 0.17%", "O 40%, Fe 27%, Si 17%, Mg 11%, S 3%, Ca 1%, Al 1%"));

    // ---------------------------------------------------------------- stars
    static double starLuminosity(double gm) {
        double mu = gm / G / MSUN;
        double l = mu < 0.43 ? 0.23 * Math.pow(mu, 2.3) : mu < 2 ? Math.pow(mu, 4) : mu < 55 ? 1.4 * Math.pow(mu, 3.5) : 32000 * mu;
        return l * LSUN;
    }

    static double starTeff(double gm, double r) { return Math.pow(starLuminosity(gm) / (4 * Math.PI * r * r * SIGMA), 0.25); }

    static String spectralClass(double t) {
        return t > 30000 ? "O" : t > 10000 ? "B" : t > 7500 ? "A" : t > 6000 ? "F" : t > 5200 ? "G" : t > 3700 ? "K" : "M";
    }

    // ---------------------------------------------------------------- composition helpers
    static final String[] ORDER = {"H", "He", "O", "C", "N", "Fe", "Ni", "Si", "Mg", "S", "Ca", "Al", "Ne", "Na"};

    static void add(Map<String, Double> m, String k, double v) { m.merge(k, v, Double::sum); }

    static void rock(Map<String, Double> m, double w, double feFrac) {
        double ni = feFrac * 0.055, s = 1 - feFrac - ni;
        add(m, "Fe", w * (feFrac + s * 0.063)); add(m, "Ni", w * ni);
        add(m, "O", w * s * 0.44); add(m, "Mg", w * s * 0.228); add(m, "Si", w * s * 0.21);
        add(m, "Ca", w * s * 0.025); add(m, "Al", w * s * 0.0235); add(m, "S", w * s * 0.02); add(m, "Na", w * s * 0.003);
    }

    static void ices(Map<String, Double> m, double w) { // H2O 70 / CH4 15 / NH3 15 (by mass)
        add(m, "O", w * 0.622); add(m, "H", w * 0.142); add(m, "C", w * 0.1125); add(m, "N", w * 0.1236);
    }

    static void envelope(Map<String, Double> m, double w) { add(m, "H", w * 0.74); add(m, "He", w * 0.26); }

    static void fill(List<String> out, Map<String, Double> m, int max) {
        double tot = 0; for (double v : m.values()) tot += v;
        List<Map.Entry<String, Double>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < Math.min(max, l.size()); i++) {
            double p = 100 * l.get(i).getValue() / tot;
            out.add(p >= 0.1 ? String.format("%s %.1f%%", l.get(i).getKey(), p) : l.get(i).getKey() + " <0.1%");
        }
    }

    // ---------------------------------------------------------------- main entry
    /**
     * @param starGm / starR  the host star (0 when unknown)   @param aStar distance planet(or its parent)->star, metres
     * @param isStar  true for the root of the hierarchy       @param moon true when the body orbits a non-star
     */
    static Info analyse(String id, double r, double gm, double rot, boolean isStar, boolean moon, double starGm, double starR, double aStar) {
        Info o = new Info();
        o.radius = r; o.mass = gm / G;
        o.gravity = gm / (r * r); o.vEsc = Math.sqrt(2 * gm / r);
        o.density = o.mass / (4.0 / 3 * Math.PI * r * r * r);
        SplittableRandom rnd = new SplittableRandom(id.hashCode() * 0x9E3779B97F4A7C15L + 0x1234567L);
        double mE = o.mass / MEARTH;

        if (isStar) {
            o.star = true; o.estimated = true;
            double mu = o.mass / MSUN;
            o.lum = starLuminosity(gm); o.teff = starTeff(gm, r);
            o.spectral = spectralClass(o.teff);
            o.cls = mu < 0.075 ? "browndwarf" : "star";
            o.tSurf = o.teff; o.tempLabel = "info.tphoto";
            double z = 0.005 + 0.02 * rnd.nextDouble(), y = 0.25 - 0.5 * z;
            Map<String, Double> m = new HashMap<>();
            add(m, "H", 1 - y - z); add(m, "He", y);
            add(m, "O", z * 0.45); add(m, "C", z * 0.2); add(m, "Fe", z * 0.12); add(m, "Ne", z * 0.1); add(m, "N", z * 0.06); add(m, "Si", z * 0.07);
            fill(o.elements, m, 7);
            return o;
        }

        Known k = KNOWN.get(id);
        double lstar = starGm > 0 ? starLuminosity(starGm) : 0;
        double albedo;
        // ---- classification
        double rho0 = o.density / (1 + 0.25 * Math.sqrt(mE));            // rough uncompressed density
        boolean gas = mE > 50 && o.density < 2600, iceG = !gas && mE > 10 && o.density < 2600, mini = !gas && !iceG && mE > 2 && o.density < 3200;
        boolean icy = !gas && !iceG && !mini && o.density < 2300;
        if (gas) o.cls = "gas"; else if (iceG) o.cls = "ice"; else if (mini) o.cls = "mini";
        else if (icy) o.cls = moon ? "icymoon" : "icybody";
        else o.cls = mE > 2 ? "superearth" : moon ? "rockymoon" : "rocky";
        o.estimated = k == null;

        if (k != null) albedo = k.albedo;
        else if (gas) albedo = 0.34 + 0.15 * rnd.nextDouble();
        else if (iceG || mini) albedo = 0.29 + 0.1 * rnd.nextDouble();
        else if (icy) albedo = 0.4 + 0.45 * rnd.nextDouble();
        else albedo = 0.07 + 0.3 * rnd.nextDouble();

        o.teq = lstar > 0 && aStar > 0 ? Math.pow(lstar * (1 - albedo) / (16 * Math.PI * SIGMA * aStar * aStar), 0.25) : 3;

        // ---- composition
        Map<String, Double> m = new HashMap<>();
        if (gas) {
            double z = Math.max(0.05, Math.min(0.5, 0.5 - 0.17 * Math.log10(mE)));
            envelope(m, 1 - z);
            add(m, "O", z * 0.40); add(m, "C", z * 0.15); add(m, "Fe", z * 0.12); add(m, "Si", z * 0.10); add(m, "Mg", z * 0.07);
            add(m, "N", z * 0.05); add(m, "Ne", z * 0.04); add(m, "S", z * 0.04); add(m, "Ni", z * 0.01); add(m, "Ca", z * 0.01); add(m, "Al", z * 0.01);
        } else if (iceG || mini) {
            double e = iceG ? 0.12 : 0.04, ic = iceG ? 0.62 : 0.30;
            envelope(m, e); ices(m, (1 - e) * ic); rock(m, (1 - e) * (1 - ic), 0.30);
        } else if (icy) {
            double fi = Math.max(0.05, Math.min(0.9, (3300 - rho0) / 2350 * 0.95));
            ices(m, fi); // treat as water-dominated: bias O/H
            add(m, "O", fi * 0.2); add(m, "H", fi * 0.05);
            rock(m, 1 - fi, 0.15);
        } else {
            double t = Math.max(0, (rho0 - 3330) / 1870);
            rock(m, 1, Math.max(0.02, Math.min(0.85, 0.10 + 0.60 * Math.pow(t, 1.5))));
        }
        if (k != null) { o.elements.add(k.elements); } else fill(o.elements, m, 8);

        // ---- atmosphere / temperature
        if (gas || iceG || mini) {
            o.pressure = 1e5; o.tempLabel = "info.tbar";
            o.tSurf = o.teq * (gas ? 1.5 : 1.3);
            double ch4 = iceG ? 0.015 + 0.01 * rnd.nextDouble() : gas ? 0.002 + 0.003 * rnd.nextDouble() : 0.003 + 0.01 * rnd.nextDouble();
            double he = 0.15 + 0.04 * rnd.nextDouble();
            o.atmosphere = String.format("H2 %.1f%%, He %.1f%%, CH4 %.2f%%, traces NH3, H2O", 100 * (1 - he - ch4), 100 * he, 100 * ch4);
            o.scaleHeight = KB * o.tSurf / (2.3 * AMU * o.gravity);
            return o;
        }
        double vthCO2 = Math.sqrt(2 * KB * Math.max(o.teq, 20) / (44 * AMU));
        boolean retains = o.vEsc / vthCO2 >= 9;
        boolean thin = (mE > 0.07 && retains) || (o.teq < 130 && mE > 0.015 && o.vEsc / Math.sqrt(2 * KB * Math.max(o.teq, 20) / (28 * AMU)) >= 9 && rnd.nextDouble() < 0.5);
        if (k != null) {
            o.pressure = k.pressure; o.tSurf = k.meanK; o.atmosphere = k.atmosphere; o.scaleHeight = k.scaleH;
            return o;
        }
        if (!thin) {
            o.pressure = 1e-9; o.tSurf = o.teq * 0.97;
            o.atmosphere = "none (trace exosphere)";
            return o;
        }
        double pBar = Math.pow(10, Math.log10(0.005) + (Math.log10(100) - Math.log10(0.005)) * rnd.nextDouble());
        pBar *= Math.max(0.2, Math.min(3, Math.pow(Math.max(mE, 0.02), 0.4)));
        if (o.teq < 140) pBar = Math.min(pBar, 3 + rnd.nextDouble());
        o.pressure = pBar * 1e5;
        double mu;
        if (o.teq < 140) {
            double ch4 = 0.02 + 0.035 * rnd.nextDouble();
            o.atmosphere = String.format("N2 %.1f%%, CH4 %.1f%%, traces H2", 100 * (0.998 - ch4), 100 * ch4); mu = 28 * (1 - ch4) + 16 * ch4;
        } else if (o.teq < 400 && rnd.nextDouble() < 0.5) {
            double co2 = 0.02 + 0.18 * rnd.nextDouble(), ar = 0.005 + 0.01 * rnd.nextDouble(), h2o = 0.03 * rnd.nextDouble();
            o.atmosphere = String.format("N2 %.1f%%, CO2 %.1f%%, Ar %.1f%%, H2O vapour %.1f%%", 100 * (1 - co2 - ar - h2o), 100 * co2, 100 * ar, 100 * h2o);
            mu = 28 * (1 - co2 - ar - h2o) + 44 * co2 + 40 * ar + 18 * h2o;
        } else {
            double n2 = 0.025 + 0.035 * rnd.nextDouble(), ar = 0.008 + 0.01 * rnd.nextDouble();
            o.atmosphere = String.format("CO2 %.1f%%, N2 %.1f%%, Ar %.1f%%, traces SO2", 100 * (1 - n2 - ar), 100 * n2, 100 * ar);
            mu = 44 * (1 - n2 - ar) + 28 * n2 + 40 * ar;
        }
        double tau = 0.87 * Math.pow(o.pressure / P_EARTH, 0.74);         // calibrated on Earth / Venus / Titan
        o.tSurf = o.teq * Math.pow(1 + 0.75 * tau, 0.25);
        o.scaleHeight = KB * o.tSurf / (mu * AMU * o.gravity);
        return o;
    }

    // ---------------------------------------------------------------- formatting
    static String pa(double p) {
        if (p < 0) return "n/a";
        if (p >= 1e6) return String.format("%.2f MPa (%.0f bar)", p / 1e6, p / 1e5);
        if (p >= 1e3) return String.format("%.1f kPa (%.2f bar)", p / 1e3, p / 1e5);
        return String.format("%.3g Pa", p);
    }

    static String temp(double k) { return Double.isNaN(k) ? "n/a" : String.format("%.0f K (%.0f C)", k, k - 273.15); }
}
