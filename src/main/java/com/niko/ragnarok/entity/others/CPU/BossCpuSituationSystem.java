package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.entity.LivingEntity;

/**
 * Converts live entities and combat events into a stable observation for CPU modules.
 * The nearby target count comes from the target system's cached scan (no second world query).
 */
public final class BossCpuSituationSystem {
    private LivingEntity observedTarget;
    private boolean targetWasAttacking;
    private boolean targetWasAirborne;
    private int telegraphTicks;
    private int recoveryTicks;

    public BossCpuSituation observe(LivingEntity owner, LivingEntity target, BossCpuProfile profile,
                                    boolean attacking, double resourceFraction, boolean recentHitReaction,
                                    boolean incomingThreat, int nearbyTargets) {
        if (target != observedTarget) {
            observedTarget = target;
            targetWasAttacking = false;
            targetWasAirborne = target != null && !target.onGround();
            telegraphTicks = 0;
            recoveryTicks = 0;
        }

        boolean landed = target != null && targetWasAirborne && target.onGround();
        targetWasAirborne = target != null && !target.onGround();

        if (attacking && !targetWasAttacking) telegraphTicks = profile.difficulty().reactionDelayTicks();
        if (attacking) recoveryTicks = 0;
        else if (landed) recoveryTicks = Math.max(recoveryTicks, 8);
        else if (targetWasAttacking) recoveryTicks = 12;
        else if (recoveryTicks > 0) recoveryTicks--;

        boolean telegraph = attacking && telegraphTicks <= 0;
        if (attacking && telegraphTicks > 0) telegraphTicks--;
        if (!attacking) telegraphTicks = 0;
        targetWasAttacking = attacking;

        if (target == null) {
            return new BossCpuSituation(null, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                    Double.POSITIVE_INFINITY, healthFraction(owner), 0.0D, resourceFraction, 0, false,
                    false, false, 0, incomingThreat, false, owner.onGround(), recentHitReaction,
                    BossCpuPrediction.NONE);
        }

        double distance = owner.distanceTo(target);
        double horizontalDistance = owner.position().subtract(target.position())
                .multiply(1.0D, 0.0D, 1.0D).length();
        return new BossCpuSituation(target, distance, horizontalDistance,
                Math.abs(owner.getY() - target.getY()), healthFraction(owner),
                healthFraction(target), clamp01(resourceFraction), nearbyTargets,
                attacking, telegraph, recoveryTicks > 0, recoveryTicks,
                incomingThreat, owner.hasLineOfSight(target), owner.onGround(), recentHitReaction,
                BossCpuPrediction.NONE);
    }

    public void reset() {
        observedTarget = null;
        targetWasAttacking = false;
        targetWasAirborne = false;
        telegraphTicks = 0;
        recoveryTicks = 0;
    }

    private static double healthFraction(LivingEntity entity) {
        return entity.getMaxHealth() <= 0.0F ? 0.0D : clamp01(entity.getHealth() / entity.getMaxHealth());
    }

    private static double clamp01(double value) { return Math.max(0.0D, Math.min(1.0D, value)); }
}
