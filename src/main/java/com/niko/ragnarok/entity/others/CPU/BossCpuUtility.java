package com.niko.ragnarok.entity.others.CPU;

/** Response curves and consideration blending for the utility half of the hybrid CPU. */
public final class BossCpuUtility {
    private BossCpuUtility() {}

    public static double clamp01(double v) { return v < 0.0D ? 0.0D : Math.min(v, 1.0D); }

    /** 0 at lo, 1 at hi, linear between. */
    public static double linear(double x, double lo, double hi) {
        if (hi == lo) return x >= hi ? 1.0D : 0.0D;
        return clamp01((x - lo) / (hi - lo));
    }

    /** Smoothstep version of {@link #linear}. */
    public static double smooth(double x, double lo, double hi) {
        double t = linear(x, lo, hi);
        return t * t * (3.0D - 2.0D * t);
    }

    public static double logistic(double x, double mid, double steepness) {
        return 1.0D / (1.0D + Math.exp(-steepness * (x - mid)));
    }

    /** 1 inside [lo, hi], falling linearly to 0 over {@code soft} outside the band. */
    public static double band(double x, double lo, double hi, double soft) {
        if (x < lo) return soft <= 0.0D ? 0.0D : clamp01(1.0D - (lo - x) / soft);
        if (x > hi) return soft <= 0.0D ? 0.0D : clamp01(1.0D - (x - hi) / soft);
        return 1.0D;
    }

    /**
     * Multiplies considerations with a compensation factor so that actions with many
     * considerations are not unfairly punished. Any zero consideration vetoes the action.
     */
    public static double combine(double... considerations) {
        if (considerations.length == 0) return 0.0D;
        double product = 1.0D;
        for (double value : considerations) {
            double v = clamp01(value);
            if (v <= 0.0D) return 0.0D;
            product *= v;
        }
        double makeUp = 1.0D - 1.0D / considerations.length;
        return clamp01(product + makeUp * (1.0D - product) * product);
    }
}
