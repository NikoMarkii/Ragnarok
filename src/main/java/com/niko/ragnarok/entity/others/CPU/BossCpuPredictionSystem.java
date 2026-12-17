package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.clamp01;

/**
 * Predictive half of the hybrid AI.
 * - Builds its own velocity/acceleration from position history (server-side player deltaMovement is unreliable).
 * - Estimates attack ETA, punish windows and target agility.
 * - Learns per-target hit rates of each boss action (EMA) so utility scores reflect what actually works.
 */
public final class BossCpuPredictionSystem {
    private static final int HISTORY = 24;

    private final Vec3[] buffer = new Vec3[HISTORY];
    private int head;
    private int size;
    private LivingEntity tracked;
    private Vec3 vel = Vec3.ZERO;
    private Vec3 acc = Vec3.ZERO;
    private double closing;
    private double lastDistance = -1.0D;
    private double mobility = 0.3D;
    private final Map<UUID, EnumMap<BossCpuAction, Double>> hitRates = new HashMap<>();

    public BossCpuPrediction observe(LivingEntity owner, LivingEntity target, BossCpuProfile profile,
                                     boolean attacking, boolean recovering, int recoveryTicks) {
        if (target != tracked) {
            tracked = target;
            head = 0;
            size = 0;
            vel = Vec3.ZERO;
            acc = Vec3.ZERO;
            closing = 0.0D;
            lastDistance = -1.0D;
            mobility = 0.3D;
        }
        if (target == null) return BossCpuPrediction.NONE;

        push(target.position());
        int window = Math.min(size - 1, 4);
        Vec3 raw = window > 0 ? at(0).subtract(at(window)).scale(1.0D / window) : Vec3.ZERO;
        Vec3 smoothed = vel.scale(0.5D).add(raw.scale(0.5D));
        acc = acc.scale(0.7D).add(smoothed.subtract(vel).scale(0.3D));
        double accLength = acc.length();
        if (accLength > 0.08D) acc = acc.scale(0.08D / accLength);
        vel = smoothed;

        Vec3 delta = target.position().subtract(owner.position());
        double dist = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        if (lastDistance >= 0.0D) closing = closing * 0.6D + (lastDistance - dist) * 0.4D;
        lastDistance = dist;

        double lateral = 0.0D;
        if (dist > 1.0E-4D) {
            double sideX = -delta.z / dist;
            double sideZ = delta.x / dist;
            lateral = Math.abs(vel.x * sideX + vel.z * sideZ);
        }
        mobility = mobility * 0.96D + clamp01(lateral / 0.25D + (vel.y > 0.2D ? 0.5D : 0.0D)) * 0.04D;

        boolean airborne = !target.onGround();
        double reach = profile.meleeRange() + 1.5D;
        double eta = BossCpuPrediction.NO_THREAT;
        double confidence = 0.0D;
        if (attacking) {
            eta = dist <= reach ? 0.0D : (dist - reach) / Math.max(0.05D, closing);
            confidence = dist <= reach + 2.5D ? 0.85D : 0.4D;
        } else if (closing > 0.15D && dist > reach) {
            eta = (dist - reach) / closing;
            confidence = 0.25D;
        }
        if (eta > 60.0D) eta = BossCpuPrediction.NO_THREAT;

        double opening = recovering ? 0.55D + 0.45D * clamp01(recoveryTicks / 12.0D) : 0.0D;
        if (airborne && vel.y < -0.1D) opening += 0.1D;
        opening = clamp01(opening + 0.1D * (1.0D - mobility));

        BossCpuPrediction.Intent intent;
        double speed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        if (attacking) intent = BossCpuPrediction.Intent.ATTACKING;
        else if (airborne) intent = BossCpuPrediction.Intent.AIRBORNE;
        else if (speed < 0.03D) intent = BossCpuPrediction.Intent.IDLE;
        else if (closing > 0.08D) intent = BossCpuPrediction.Intent.APPROACHING;
        else if (closing < -0.08D) intent = BossCpuPrediction.Intent.RETREATING;
        else intent = BossCpuPrediction.Intent.STRAFING;

        double leadScale = clamp01(profile.difficulty().decisionAccuracy() * (1.0D - 0.5D * mobility))
                * Math.min(1.0D, size / 6.0D);
        return new BossCpuPrediction(target.position(), vel, acc, airborne, leadScale, closing, eta,
                confidence, opening, mobility, intent);
    }

    /** Adapters/controller report whether a boss attack connected so utility can learn what works. */
    public void recordOutcome(LivingEntity target, BossCpuAction action, boolean hit) {
        if (target == null) return;
        if (hitRates.size() > 16) hitRates.clear();
        EnumMap<BossCpuAction, Double> map = hitRates.computeIfAbsent(target.getUUID(),
                key -> new EnumMap<>(BossCpuAction.class));
        double rate = map.getOrDefault(action, 0.5D);
        map.put(action, rate + ((hit ? 1.0D : 0.0D) - rate) * 0.2D);
    }

    public double hitProbability(LivingEntity target, BossCpuAction action) {
        if (target == null) return 0.5D;
        EnumMap<BossCpuAction, Double> map = hitRates.get(target.getUUID());
        return map == null ? 0.5D : map.getOrDefault(action, 0.5D);
    }

    public void reset() {
        tracked = null;
        head = 0;
        size = 0;
        vel = Vec3.ZERO;
        acc = Vec3.ZERO;
        closing = 0.0D;
        lastDistance = -1.0D;
        mobility = 0.3D;
        hitRates.clear();
    }

    private void push(Vec3 position) {
        buffer[head] = position;
        head = (head + 1) % HISTORY;
        size = Math.min(size + 1, HISTORY);
    }

    private Vec3 at(int ticksAgo) {
        return buffer[Math.floorMod(head - 1 - ticksAgo, HISTORY)];
    }
}
