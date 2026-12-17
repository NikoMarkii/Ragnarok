package com.niko.ragnarok.entity.others;

import net.minecraft.util.RandomSource;

/**
 * Reusable tactical decision layer for humanoid machine bosses.
 *
 * <p>Bosses provide a profile and the actions they can currently perform. This class tracks
 * opponent windup/recovery, scores feasible tactics, varies repeated choices, and returns an
 * intent; animation timing, damage, and weapon selection stay with the boss-specific goal.</p>
 */
public final class HumanoidMachineCombatBrain {
    public enum Intent {
        CONTINUE_ACTION, RECOVER, EVADE, BACKSTEP, MELEE, RANGED, BOOST, APPROACH, ORBIT
    }

    public record Profile(double meleeRange, double preferredRange, double lowResourceThreshold,
                          int threatWindowTicks, int opponentRecoveryTicks,
                          int landingRecoveryTicks,
                          double aggression, double defense, double rangedPreference,
                          double mobilityPreference, double punishBonus, double unpredictability,
                          double dodgeChance) {}

    public record OpponentRead(boolean attacking, boolean attackTelegraph, boolean landed,
                               boolean recovering, int recoveryTicks) {}

    public record Situation(double distance, double resourceFraction,
                            boolean actionLocked, boolean needsRecovery,
                            boolean canDodge, boolean canBackstep, boolean canMelee,
                            boolean canRanged, boolean canBoost,
                            boolean recentHitReaction, boolean incomingProjectile,
                            double dodgeChance) {}

    private boolean targetWasAttacking;
    private boolean targetWasAirborne;
    private int attackTelegraphTicks;
    private int recoveryTicks;
    private int consecutiveDodges;
    private int dodgeChainTicks;
    private Intent previousIntent;
    private int repeatedIntentTicks;

    /** Samples a target's attack animation and exposes a short read window and recovery window. */
    public OpponentRead observe(boolean targetAttacking, boolean targetOnGround, Profile profile) {
        if (targetAttacking && !targetWasAttacking) attackTelegraphTicks = profile.threatWindowTicks();
        boolean landed = targetWasAirborne && targetOnGround;
        targetWasAirborne = !targetOnGround;

        if (targetAttacking) {
            recoveryTicks = 0;
        } else if (landed) {
            recoveryTicks = Math.max(recoveryTicks, profile.landingRecoveryTicks());
        } else if (targetWasAttacking) {
            recoveryTicks = profile.opponentRecoveryTicks();
        } else if (recoveryTicks > 0) {
            recoveryTicks--;
        }
        targetWasAttacking = targetAttacking;

        boolean telegraph = attackTelegraphTicks > 0;
        if (attackTelegraphTicks > 0) attackTelegraphTicks--;
        if (dodgeChainTicks > 0 && --dodgeChainTicks == 0) consecutiveDodges = 0;
        return new OpponentRead(targetAttacking, telegraph, landed, recoveryTicks > 0, recoveryTicks);
    }

    /** Scores only feasible actions, then adds small controlled variation to avoid fixed loops. */
    public Intent choose(Situation situation, OpponentRead opponent, Profile profile, RandomSource random) {
        if (situation.actionLocked()) return remember(Intent.CONTINUE_ACTION);
        if (situation.needsRecovery()) return remember(Intent.RECOVER);

        Intent best = situation.distance() > profile.meleeRange() ? Intent.APPROACH : Intent.ORBIT;
        double bestScore = situation.distance() > profile.preferredRange() ? 0.26D : 0.20D;

        if (situation.canDodge() && (opponent.attackTelegraph() || situation.recentHitReaction()
                || situation.incomingProjectile())) {
            double chance = Math.max(0.0D, situation.dodgeChance() - consecutiveDodges * 0.24D);
            if (random.nextDouble() < chance) {
                recordExecuted(Intent.EVADE);
                return Intent.EVADE;
            }
        }

        if (situation.canBackstep()) {
            double score = score(Intent.BACKSTEP,
                    0.55D * profile.defense() + (opponent.recovering() ? -0.4D : 0.15D), profile, random);
            if (score > bestScore) { best = Intent.BACKSTEP; bestScore = score; }
        }

        double punish = opponent.recovering() ? profile.punishBonus() : 0.0D;
        if (situation.canMelee()) {
            double score = 1.0D + profile.aggression() + punish;
            double weighted = score(Intent.MELEE, score, profile, random);
            if (weighted > bestScore) { best = Intent.MELEE; bestScore = weighted; }
        }
        if (situation.canRanged()) {
            double rangeBias = situation.distance() > profile.preferredRange() ? 0.3D : 0.0D;
            double score = 0.65D + profile.rangedPreference() + rangeBias + punish;
            double weighted = score(Intent.RANGED, score, profile, random);
            if (weighted > bestScore) { best = Intent.RANGED; bestScore = weighted; }
        }
        if (situation.canBoost()) {
            double resourceBonus = situation.resourceFraction() > 0.8D ? 0.25D : 0.0D;
            double lowResourcePenalty = situation.resourceFraction() < profile.lowResourceThreshold() ? 0.55D : 0.0D;
            double score = 0.55D + profile.aggression() + profile.mobilityPreference() * 0.2D
                    + resourceBonus + punish - lowResourcePenalty;
            double weighted = score(Intent.BOOST, score, profile, random);
            if (weighted > bestScore) { best = Intent.BOOST; bestScore = weighted; }
        }
        Intent selected = remember(best);
        if (selected == Intent.MELEE || selected == Intent.RANGED) {
            consecutiveDodges = 0;
            dodgeChainTicks = 0;
        }
        return selected;
    }

    /** Records a reaction that interrupts an action already in progress. */
    public void recordExecuted(Intent intent) {
        remember(intent);
        if (intent == Intent.EVADE) {
            consecutiveDodges++;
            dodgeChainTicks = 60;
        }
    }

    /** Consumes the current windup read after a successful reaction. */
    public void consumeThreatWindow() { attackTelegraphTicks = 0; }

    public void resetTargetRead() {
        targetWasAttacking = false;
        targetWasAirborne = false;
        attackTelegraphTicks = 0;
        recoveryTicks = 0;
        consecutiveDodges = 0;
        dodgeChainTicks = 0;
        previousIntent = null;
        repeatedIntentTicks = 0;
    }

    private Intent remember(Intent intent) {
        if (previousIntent == intent) repeatedIntentTicks++;
        else {
            previousIntent = intent;
            repeatedIntentTicks = 0;
        }
        return intent;
    }

    private double score(Intent candidate, double baseScore, Profile profile, RandomSource random) {
        double repeatPenalty = previousIntent == candidate
                ? Math.min(0.28D, repeatedIntentTicks * 0.035D) : 0.0D;
        return baseScore - repeatPenalty
                + (random.nextDouble() - 0.5D) * profile.unpredictability();
    }
}
