package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.clamp01;

/**
 * Multi-target aware lock-on: candidates are scored (proximity, threat table, aggression toward the boss,
 * weakness, line of sight, stickiness) and switching needs a clear margin plus a cooldown, so the boss
 * neither flickers between players nor ignores the one hurting it. Scans are cached for a few ticks.
 */
public final class BossCpuTargetSystem {
    private static final int SCAN_INTERVAL = 5;

    private final Map<UUID, Double> threat = new HashMap<>();
    private List<LivingEntity> candidates = List.of();
    private int scanTimer;
    private int switchCooldown;

    /** Adapters call this (through the controller) when the boss takes damage. */
    public void recordDamage(LivingEntity attacker, double amount) {
        if (attacker == null || amount <= 0.0D) return;
        threat.merge(attacker.getUUID(), amount, Double::sum);
    }

    public LivingEntity update(LivingEntity owner, LivingEntity current, LivingEntity recentAttacker,
                               BossCpuProfile profile, Predicate<LivingEntity> targetable) {
        if (switchCooldown > 0) switchCooldown--;
        threat.replaceAll((key, value) -> value * 0.998D);
        threat.values().removeIf(value -> value < 0.05D);

        double range = profile.scanRange();
        boolean currentValid = isValid(current, owner, range, targetable);
        LivingEntity attacker = isValid(recentAttacker, owner, range, targetable) ? recentAttacker : null;
        if (--scanTimer <= 0 || !currentValid || (attacker != null && !candidates.contains(attacker))) {
            AABB area = owner.getBoundingBox().inflate(range);
            candidates = owner.level().getEntitiesOfClass(LivingEntity.class, area,
                    candidate -> isValid(candidate, owner, range, targetable));
            scanTimer = SCAN_INTERVAL;
        }

        double currentScore = currentValid ? score(owner, current, current, attacker, profile) : -1.0D;
        LivingEntity best = null;
        double bestScore = -1.0D;
        for (LivingEntity candidate : candidates) {
            if (candidate == current || !isValid(candidate, owner, range, targetable)) continue;
            double value = score(owner, candidate, current, attacker, profile);
            if (value > bestScore) {
                bestScore = value;
                best = candidate;
            }
        }

        if (!currentValid) {
            switchCooldown = profile.targetSwitchCooldown();
            return best;
        }
        if (switchCooldown > 0 || best == null) return current;
        if (bestScore > currentScore * 1.2D + 0.05D) {
            switchCooldown = profile.targetSwitchCooldown();
            return best;
        }
        return current;
    }

    public int nearbyCount(LivingEntity owner, BossCpuProfile profile, Predicate<LivingEntity> targetable) {
        int count = 0;
        for (LivingEntity candidate : candidates) {
            if (isValid(candidate, owner, profile.scanRange(), targetable)) count++;
        }
        return count;
    }

    public void reset() {
        threat.clear();
        candidates = List.of();
        scanTimer = 0;
        switchCooldown = 0;
    }

    private double score(LivingEntity owner, LivingEntity candidate, LivingEntity current,
                         LivingEntity attacker, BossCpuProfile profile) {
        double distance = Math.sqrt(candidate.distanceToSqr(owner));
        double proximity = 1.0D - clamp01(distance / profile.scanRange());
        double accumulated = threat.getOrDefault(candidate.getUUID(), 0.0D);
        double threatShare = accumulated / (accumulated + 10.0D);
        double attackingMe = candidate.getAttackAnim(0.0F) > 0.20F
                && distance < profile.meleeRange() + 3.0D ? 1.0D : 0.0D;
        double weak = 1.0D - (candidate.getMaxHealth() <= 0.0F ? 1.0D
                : clamp01(candidate.getHealth() / candidate.getMaxHealth()));
        double sight = owner.hasLineOfSight(candidate) ? 1.0D : 0.0D;
        return 0.35D * proximity + 0.25D * threatShare + 0.15D * attackingMe + 0.05D * weak
                + 0.10D * sight + (candidate == attacker ? 0.20D : 0.0D)
                + (candidate == current ? 0.25D : 0.0D);
    }

    private static boolean isValid(LivingEntity candidate, LivingEntity owner, double range,
                                   Predicate<LivingEntity> targetable) {
        return candidate != null && candidate != owner && candidate.isAlive()
                && candidate.distanceToSqr(owner) <= range * range && targetable.test(candidate);
    }
}
