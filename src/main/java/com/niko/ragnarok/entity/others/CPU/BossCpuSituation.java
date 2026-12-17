package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.entity.LivingEntity;

/** Immutable observation passed between perception, prediction, defense, combat and movement modules. */
public record BossCpuSituation(
        LivingEntity target,
        double distance,
        double horizontalDistance,
        double verticalDistance,
        double healthFraction,
        double targetHealthFraction,
        double resourceFraction,
        int targetCount,
        boolean targetAttacking,
        boolean attackTelegraph,
        boolean targetRecovering,
        int targetRecoveryTicks,
        boolean incomingThreat,
        boolean lineOfSight,
        boolean onGround,
        boolean recentHitReaction,
        BossCpuPrediction prediction) {

    public BossCpuSituation withPrediction(BossCpuPrediction next) {
        return new BossCpuSituation(target, distance, horizontalDistance, verticalDistance, healthFraction,
                targetHealthFraction, resourceFraction, targetCount, targetAttacking, attackTelegraph,
                targetRecovering, targetRecoveryTicks, incomingThreat, lineOfSight, onGround,
                recentHitReaction, next);
    }
}
