package com.niko.ragnarok.entity.others.CPU;

import java.util.List;

/** Per-boss personality and reaction tuning for the reusable boss CPU. */
public record BossCpuProfile(
        double preferredRange,
        double meleeRange,
        double scanRange,
        double aggression,
        double defense,
        double rangedPreference,
        double mobilityPreference,
        double resourceConservation,
        double attackFrequency,
        double dodgeFrequency,
        double unpredictability,
        int targetSwitchCooldown,
        Difficulty difficulty,
        List<Double> phaseHealthThresholds) {

    public BossCpuProfile(double preferredRange, double meleeRange, double scanRange,
                          double aggression, double defense, double rangedPreference,
                          double mobilityPreference, double resourceConservation,
                          double attackFrequency, double dodgeFrequency, double unpredictability,
                          int targetSwitchCooldown, Difficulty difficulty) {
        this(preferredRange, meleeRange, scanRange, aggression, defense, rangedPreference,
                mobilityPreference, resourceConservation, attackFrequency, dodgeFrequency,
                unpredictability, targetSwitchCooldown, difficulty, List.of(0.66D, 0.33D));
    }

    public BossCpuProfile {
        preferredRange = Math.max(1.0D, preferredRange);
        meleeRange = Math.max(0.0D, meleeRange);
        scanRange = Math.max(preferredRange, scanRange);
        targetSwitchCooldown = Math.max(0, targetSwitchCooldown);
        difficulty = difficulty == null ? Difficulty.NORMAL : difficulty;
        phaseHealthThresholds = phaseHealthThresholds == null
                ? List.of(0.66D, 0.33D)
                : phaseHealthThresholds.stream().filter(value -> value > 0.0D && value < 1.0D)
                        .sorted(java.util.Comparator.reverseOrder()).toList();
    }

    /** Skill changes response quality and timing without granting impossible information. */
    public enum Difficulty {
        EASY(5, 0.72D, 0.75D, 0.80D, 0.32D),
        NORMAL(2, 0.90D, 1.00D, 1.00D, 0.20D),
        HARD(1, 1.00D, 1.12D, 1.08D, 0.12D),
        EXPERT(0, 1.05D, 1.20D, 1.15D, 0.08D);

        private final int reactionDelayTicks;
        private final double decisionAccuracy;
        private final double defenseScale;
        private final double attackScale;
        private final double scoreNoise;

        Difficulty(int reactionDelayTicks, double decisionAccuracy, double defenseScale,
                   double attackScale, double scoreNoise) {
            this.reactionDelayTicks = reactionDelayTicks;
            this.decisionAccuracy = decisionAccuracy;
            this.defenseScale = defenseScale;
            this.attackScale = attackScale;
            this.scoreNoise = scoreNoise;
        }

        public int reactionDelayTicks() { return reactionDelayTicks; }
        public double decisionAccuracy() { return decisionAccuracy; }
        public double defenseScale() { return defenseScale; }
        public double attackScale() { return attackScale; }
        public double scoreNoise() { return scoreNoise; }
    }
}
