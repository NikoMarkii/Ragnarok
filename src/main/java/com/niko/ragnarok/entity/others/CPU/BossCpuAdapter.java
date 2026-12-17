package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.entity.LivingEntity;

import java.util.Set;
import java.util.function.Predicate;

/** Boss-specific bridge: the common CPU decides intent, while adapters perform real abilities. */
public interface BossCpuAdapter {
    LivingEntity owner();
    BossCpuProfile profile();
    LivingEntity currentTarget();
    void setTarget(LivingEntity target);
    LivingEntity recentAttacker();
    default boolean targetAttacking(LivingEntity target) {
        return target != null && target.getAttackAnim(0.0F) > 0.20F;
    }
    Predicate<LivingEntity> targetable();
    BossCpuResourceSystem resources();
    boolean incomingThreat(LivingEntity target);
    boolean recentHitReaction();
    boolean actionLocked();
    Set<BossCpuAction> availableActions(BossCpuSituation situation, int phase);
    Set<BossCpuMovementSystem.Locomotion> locomotionCapabilities();
    void tickLockedAction(BossCpuSituation situation, int phase);
    void execute(BossCpuAction action, BossCpuSituation situation, int phase);
    void move(BossCpuMovementSystem.Command command, BossCpuSituation situation, int phase);
    void onNoTarget();
    void onTargetChanged(LivingEntity previous, LivingEntity next);
    void onPhaseChanged(int previousPhase, int nextPhase);

    /**
     * Declares range, endlag, cost, cooldown and projectile speed of an action. Override per boss
     * (e.g. a slow laser with 30 ticks of endlag, a teleport with a long cooldown). The brain scores
     * every boss from these specs, so no boss-specific logic leaks into the common CPU.
     */
    default BossCpuActionSpec spec(BossCpuAction action) {
        return BossCpuActionSpec.defaultFor(action, profile());
    }
}
