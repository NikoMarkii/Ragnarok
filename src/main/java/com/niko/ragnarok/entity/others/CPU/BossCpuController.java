package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.entity.LivingEntity;

/**
 * Coordinates independent systems each tick:
 * target -> situation -> prediction -> (lock check) -> brain (utility + arbiter) -> movement / adapter.
 */
public final class BossCpuController {
    private final BossCpuTargetSystem targets = new BossCpuTargetSystem();
    private final BossCpuSituationSystem situations = new BossCpuSituationSystem();
    private final BossCpuPredictionSystem predictor = new BossCpuPredictionSystem();
    private final BossCpuBrain brain = new BossCpuBrain();
    private final BossCpuMovementSystem movement = new BossCpuMovementSystem();
    private final BossCpuPhaseSystem phases = new BossCpuPhaseSystem();
    private LivingEntity lastTarget;
    private int lastPhase;

    public void tick(BossCpuAdapter adapter) {
        adapter.resources().tickCooldowns();
        BossCpuProfile profile = adapter.profile();
        LivingEntity owner = adapter.owner();

        LivingEntity previous = adapter.currentTarget();
        LivingEntity target = targets.update(owner, previous, adapter.recentAttacker(), profile,
                adapter.targetable());
        if (target != previous) {
            adapter.setTarget(target);
            adapter.onTargetChanged(previous, target);
            situations.reset();
        }
        if (target == null) {
            adapter.onNoTarget();
            reset();
            return;
        }
        lastTarget = target;

        boolean attacking = adapter.targetAttacking(target);
        BossCpuSituation observed = situations.observe(owner, target, profile, attacking,
                adapter.resources().fraction(), adapter.recentHitReaction(), adapter.incomingThreat(target),
                targets.nearbyCount(owner, profile, adapter.targetable()));
        BossCpuPrediction prediction = predictor.observe(owner, target, profile, attacking,
                observed.targetRecovering(), observed.targetRecoveryTicks());
        BossCpuSituation situation = observed.withPrediction(prediction);

        int phase = phases.update(situation.healthFraction(), profile);
        if (phase != lastPhase) {
            adapter.onPhaseChanged(lastPhase, phase);
            brain.clearCommitment();
            lastPhase = phase;
        }

        boolean locked = adapter.actionLocked();
        brain.tick(locked);
        if (locked) {
            adapter.tickLockedAction(situation, phase);
            return;
        }

        var context = new BossCpuBrain.Context(situation, prediction, profile,
                adapter.availableActions(situation, phase), adapter::spec, adapter.resources(),
                action -> predictor.hitProbability(target, action), phase);
        BossCpuBrain.Decision decision = brain.decide(context, owner.getRandom());
        BossCpuAction action = decision.action();

        if (action == BossCpuAction.APPROACH || action == BossCpuAction.ORBIT
                || action == BossCpuAction.RETREAT) {
            var command = movement.chooseLocomotion(action, situation, profile,
                    adapter.locomotionCapabilities(), owner.getRandom());
            adapter.move(command, situation, phase);
        } else if (decision.fresh() || adapter.spec(action).continuous()) {
            adapter.execute(action, situation, phase);
        }
    }

    /** Call from the boss's hurt handler so multi-player threat tracking works. */
    public void notifyDamage(LivingEntity attacker, double amount) {
        targets.recordDamage(attacker, amount);
    }

    /** Call when a boss attack connects (true) or clearly misses (false); feeds hit-rate learning. */
    public void reportAttackResult(BossCpuAction action, boolean hit) {
        predictor.recordOutcome(lastTarget, action, hit);
    }

    public void reset() {
        targets.reset();
        situations.reset();
        predictor.reset();
        brain.reset();
        movement.reset();
        phases.reset();
        lastTarget = null;
        lastPhase = 0;
    }
}
