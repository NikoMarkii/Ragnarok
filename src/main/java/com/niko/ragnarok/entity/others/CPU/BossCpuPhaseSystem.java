package com.niko.ragnarok.entity.others.CPU;

/** Tracks configurable HP-based phases; the boss adapter applies phase-specific abilities. */
public final class BossCpuPhaseSystem {
    private int phase;

    public int update(double healthFraction, BossCpuProfile profile) {
        int next = 0;
        for (double threshold : profile.phaseHealthThresholds()) {
            if (healthFraction <= threshold) next++;
        }
        phase = next;
        return phase;
    }

    public int current() { return phase; }
    public void reset() { phase = 0; }
}
