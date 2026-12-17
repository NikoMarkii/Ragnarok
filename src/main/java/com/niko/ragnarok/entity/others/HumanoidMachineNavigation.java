package com.niko.ragnarok.entity.others;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Direct lock-on steering that can be shared by humanoid machine mobs. */
public class HumanoidMachineNavigation {
    private int obstacleBypassTicks;
    private int obstacleSide = 1;
    private int orbitDirection = 1;
    private int orbitSwitchTimer;
    private boolean targetWasAttacking;

    public void tick(Mob mob, LivingEntity target, double distance,
                     double preferredRange, double meleeRange, double orbitSpeed,
                     double approachSpeed, double acceleration, int obstacleBypassDuration,
                     double obstacleJumpStrength, boolean cautious) {
        mob.getNavigation().stop();

        Vec3 toTarget = target.position().subtract(mob.position()).multiply(1.0D, 0.0D, 1.0D);
        double horizontalDistance = toTarget.length();
        if (horizontalDistance < 1.0E-4D) {
            dampHorizontalMotion(mob, acceleration);
            return;
        }

        Vec3 toward = toTarget.scale(1.0D / horizontalDistance);
        Vec3 side = new Vec3(-toward.z, 0.0D, toward.x);
        boolean attacking = target.getAttackAnim(0.0F) > 0.20F;
        if (--orbitSwitchTimer <= 0 || (attacking && !targetWasAttacking)) {
            orbitDirection = mob.getRandom().nextBoolean() ? 1 : -1;
            orbitSwitchTimer = 30 + mob.getRandom().nextInt(50);
        }
        targetWasAttacking = attacking;
        int direction = orbitDirection;
        double radialWeight;
        double lateralWeight;
        double speed;

        if (cautious && distance <= preferredRange && distance > meleeRange) {
            radialWeight = -0.25D;
            lateralWeight = 1.0D;
            speed = approachSpeed * 0.6D;
        } else if (distance > preferredRange) {
            radialWeight = 1.0D;
            lateralWeight = 0.14D;
            speed = approachSpeed;
        } else if (distance > meleeRange) {
            radialWeight = 0.32D;
            lateralWeight = 0.72D;
            speed = approachSpeed * 0.78D;
        } else {
            radialWeight = -0.10D;
            lateralWeight = 1.0D;
            speed = orbitSpeed;
        }

        if (mob.horizontalCollision) {
            if (obstacleBypassTicks == 0) obstacleSide = mob.getRandom().nextBoolean() ? 1 : -1;
            obstacleBypassTicks = obstacleBypassDuration;
            if (mob.onGround()) {
                mob.getJumpControl().jump();
                Vec3 motion = mob.getDeltaMovement();
                mob.setDeltaMovement(motion.x, Math.max(motion.y, obstacleJumpStrength), motion.z);
            }
        } else if (obstacleBypassTicks > 0) {
            obstacleBypassTicks--;
        }

        if (obstacleBypassTicks > 0) {
            radialWeight = Math.max(0.18D, radialWeight);
            lateralWeight = 1.0D;
            direction = obstacleSide;
        }

        Vec3 desiredDirection = toward.scale(radialWeight).add(side.scale(lateralWeight * direction));
        if (desiredDirection.lengthSqr() > 1.0E-5D) desiredDirection = desiredDirection.normalize();
        Vec3 desiredVelocity = desiredDirection.scale(speed);
        Vec3 current = mob.getDeltaMovement();
        Vec3 smoothed = current.multiply(1.0D, 0.0D, 1.0D)
                .scale(1.0D - acceleration)
                .add(desiredVelocity.scale(acceleration));
        mob.setDeltaMovement(smoothed.x, current.y, smoothed.z);
        if (cautious) faceDirection(mob, toward, 14.0F);
        else faceDirection(mob, smoothed, 12.0F);
    }

    public void stop(Mob mob, double damping) {
        mob.getNavigation().stop();
        Vec3 movement = mob.getDeltaMovement();
        mob.setDeltaMovement(movement.x * damping, movement.y, movement.z * damping);
    }

    private static void dampHorizontalMotion(Mob mob, double acceleration) {
        Vec3 movement = mob.getDeltaMovement();
        double damping = 1.0D - acceleration;
        mob.setDeltaMovement(movement.x * damping, movement.y, movement.z * damping);
    }

    private static void faceDirection(Mob mob, Vec3 direction, float maxTurn) {
        if (direction.horizontalDistanceSqr() < 1.0E-5D) return;
        float desired = (float)(Mth.atan2(direction.z, direction.x) * (180.0D / Math.PI)) - 90.0F;
        float yaw = Mth.approachDegrees(mob.getYRot(), desired, maxTurn);
        mob.setYRot(yaw);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
    }
}
