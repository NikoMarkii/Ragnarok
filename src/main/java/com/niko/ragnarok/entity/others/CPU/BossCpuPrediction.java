package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.world.phys.Vec3;

/**
 * Output of the prediction half of the hybrid CPU: where the target will be, when it can hurt us,
 * and how punishable it currently is. Everything is derived from observed position history only.
 */
public record BossCpuPrediction(
        Vec3 position,
        Vec3 velocity,
        Vec3 acceleration,
        boolean airborne,
        /** 0..1 how much of the extrapolation the boss is allowed to trust (difficulty, target agility). */
        double leadScale,
        /** Horizontal closing speed in blocks/tick (positive = target is approaching). */
        double closingSpeed,
        /** Estimated ticks until the target's attack can reach us; {@link #NO_THREAT} if none. */
        double threatEtaTicks,
        double threatConfidence,
        /** 0..1 how punishable the target is right now (recovery, landing, low agility). */
        double opening,
        /** 0..1 smoothed lateral/vertical agility of the target. */
        double mobility,
        Intent intent) {

    public static final double NO_THREAT = 999.0D;

    public enum Intent { UNKNOWN, IDLE, APPROACHING, RETREATING, STRAFING, AIRBORNE, ATTACKING }

    public static final BossCpuPrediction NONE = new BossCpuPrediction(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
            false, 0.0D, 0.0D, NO_THREAT, 0.0D, 0.0D, 0.0D, Intent.UNKNOWN);

    public boolean isValid() { return this != NONE; }

    /** Raw extrapolated position after the given number of ticks. */
    public Vec3 positionAfter(double ticks) {
        double t = Math.max(0.0D, Math.min(ticks, 40.0D));
        double ta = Math.min(t, 8.0D);
        double x = position.x + velocity.x * t + 0.5D * acceleration.x * ta * ta;
        double z = position.z + velocity.z * t + 0.5D * acceleration.z * ta * ta;
        double y = position.y;
        if (airborne) {
            double ty = Math.min(t, 10.0D);
            y = Math.max(position.y - 3.0D, y + velocity.y * ty - 0.04D * ty * ty);
        }
        return new Vec3(x, y, z);
    }

    /** Extrapolated position blended by how much the boss may trust the prediction. */
    public Vec3 leadPosition(double ticks) {
        return position.lerp(positionAfter(ticks), leadScale);
    }

    /** Aim point for a projectile of the given speed (blocks/tick); hitscan when speed is ~0. */
    public Vec3 intercept(Vec3 origin, double projectileSpeed) {
        if (projectileSpeed <= 0.05D) return position;
        double t = origin.distanceTo(position) / projectileSpeed;
        for (int i = 0; i < 3; i++) t = origin.distanceTo(positionAfter(t)) / projectileSpeed;
        return position.lerp(positionAfter(t), leadScale);
    }
}
