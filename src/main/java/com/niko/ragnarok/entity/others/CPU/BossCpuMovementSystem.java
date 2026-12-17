package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Tactical movement planning plus direct velocity control; it never queries paths or navigation. */
public final class BossCpuMovementSystem {
    public enum Locomotion { WALK, BOOST, JUMP, TELEPORT, FLIGHT }
    public record Command(BossCpuAction intent, Locomotion locomotion) {}

    /**
     * How the body relates to the movement direction. STRAFE keeps the body on the target and slides in any
     * direction (fighting-game style). Heading mode turns the body toward the movement direction and walks
     * forward, turning first when misaligned; use it for bosses whose walk animation only goes forward.
     */
    public record Style(boolean faceMovement, float turnRate, double minTurnSpeed) {
        public static final Style STRAFE = new Style(false, 0.0F, 1.0D);
        public static Style heading(float turnRate, double minTurnSpeed) {
            return new Style(true, turnRate, Mth.clamp((float) minTurnSpeed, 0.0F, 1.0F));
        }
    }

    private int strafeSwitchTicks;
    private int strafeDirection = 1;
    private int obstacleBypassTicks;
    private int obstacleSide = 1;
    private boolean threatWasActive;
    private Locomotion heldMode = Locomotion.WALK;
    private BossCpuAction heldIntent;
    private int holdTicks;

    /** Standalone planner (intent + locomotion) for simple adapters that do not use the brain. */
    public Command choose(BossCpuSituation situation, BossCpuProfile profile,
                          Set<Locomotion> availableLocomotion, RandomSource random) {
        BossCpuAction intent;
        if (situation.healthFraction() < 0.18D && situation.distance() < profile.preferredRange()) {
            intent = BossCpuAction.RETREAT;
        } else if (situation.distance() > profile.preferredRange() + 2.0D) {
            intent = BossCpuAction.APPROACH;
        } else {
            intent = BossCpuAction.ORBIT;
        }
        return chooseLocomotion(intent, situation, profile, availableLocomotion, random);
    }

    /**
     * Picks how to realize an intent chosen by the brain. The mode is held for a few ticks so walk/jump/boost
     * do not flicker; teleport is never held because it is an instant action.
     */
    public Command chooseLocomotion(BossCpuAction intent, BossCpuSituation situation, BossCpuProfile profile,
                                    Set<Locomotion> availableLocomotion, RandomSource random) {
        if (holdTicks > 0 && heldIntent == intent && availableLocomotion.contains(heldMode)) {
            holdTicks--;
            return new Command(intent, heldMode);
        }

        Locomotion mode = Locomotion.WALK;
        if (intent == BossCpuAction.APPROACH && situation.distance() > profile.preferredRange() * 1.7D
                && situation.resourceFraction() > profile.resourceConservation()
                && availableLocomotion.contains(Locomotion.BOOST)) {
            mode = Locomotion.BOOST;
        } else if (situation.verticalDistance() > 3.0D
                && availableLocomotion.contains(Locomotion.FLIGHT)) {
            mode = Locomotion.FLIGHT;
        } else if (intent == BossCpuAction.APPROACH
                && situation.distance() > profile.preferredRange() * 2.5D
                && availableLocomotion.contains(Locomotion.TELEPORT)
                && random.nextDouble() < profile.mobilityPreference() * 0.35D) {
            mode = Locomotion.TELEPORT;
        } else if (situation.targetAttacking() && availableLocomotion.contains(Locomotion.JUMP)
                && random.nextDouble() < profile.defense() * 0.25D) {
            mode = Locomotion.JUMP;
        } else if (availableLocomotion.contains(Locomotion.WALK)) {
            mode = Locomotion.WALK;
        } else if (!availableLocomotion.isEmpty()) {
            mode = availableLocomotion.iterator().next();
        }
        heldMode = mode;
        heldIntent = intent;
        holdTicks = mode == Locomotion.TELEPORT ? 0 : 8;
        return new Command(intent, mode);
    }

    public void execute(LivingEntity owner, LivingEntity target, BossCpuSituation situation,
                        BossCpuProfile profile, Command command, double approachSpeed,
                        double orbitSpeed, double response, double obstacleJumpStrength,
                        int obstacleBypassDuration, Set<Locomotion> availableLocomotion,
                        RandomSource random) {
        execute(owner, target, situation, profile, command, approachSpeed, orbitSpeed, response,
                obstacleJumpStrength, obstacleBypassDuration, availableLocomotion, random, Style.STRAFE);
    }

    public void execute(LivingEntity owner, LivingEntity target, BossCpuSituation situation,
                        BossCpuProfile profile, Command command, double approachSpeed,
                        double orbitSpeed, double response, double obstacleJumpStrength,
                        int obstacleBypassDuration, Set<Locomotion> availableLocomotion,
                        RandomSource random, Style style) {
        Vec3 current = owner.getDeltaMovement();
        double verticalVelocity = current.y;
        // Lead the target using the prediction system (own position history), not raw deltaMovement.
        Vec3 aim = situation.prediction() != null && situation.prediction().isValid()
                ? situation.prediction().leadPosition(5.0D) : target.position();
        Vec3 toTarget = aim.subtract(owner.position()).multiply(1.0D, 0.0D, 1.0D);
        if (toTarget.lengthSqr() < 1.0E-6D) {
            stop(owner, 1.0D - response);
            return;
        }
        Vec3 toward = toTarget.normalize();
        Vec3 side = new Vec3(-toward.z, 0.0D, toward.x);

        if (--strafeSwitchTicks <= 0 || (situation.targetAttacking() && !threatWasActive)) {
            strafeDirection = random.nextBoolean() ? 1 : -1;
            strafeSwitchTicks = 30 + random.nextInt(45);
        }
        if (situation.targetAttacking() && !threatWasActive) strafeDirection = -strafeDirection;
        threatWasActive = situation.targetAttacking();

        double radial;
        double lateral;
        double speed;
        if (command.intent() == BossCpuAction.RETREAT) {
            radial = -1.0D;
            lateral = 0.25D;
            speed = approachSpeed;
        } else if (command.intent() == BossCpuAction.ORBIT) {
            // Heading mode circles on an arc that holds the preferred range instead of pure sideways sliding.
            radial = style.faceMovement()
                    ? Mth.clamp((situation.distance() - profile.preferredRange())
                            / profile.preferredRange() * 1.5D, -0.5D, 0.5D)
                    : (situation.targetAttacking() ? -0.12D : -0.04D);
            lateral = situation.targetAttacking() ? 1.15D : 0.9D;
            speed = orbitSpeed;
        } else {
            radial = situation.targetRecovering() ? 1.0D : 0.88D;
            lateral = situation.targetAttacking() ? 0.45D : 0.22D;
            speed = approachSpeed;
        }

        double mobilityScale = 0.85D + profile.mobilityPreference() * 0.25D;
        double abilityScale = command.locomotion() == Locomotion.BOOST ? 1.8D
                : command.locomotion() == Locomotion.FLIGHT ? 1.25D : 1.0D;
        int direction = strafeDirection;
        if (owner.horizontalCollision) {
            if (obstacleBypassTicks == 0) obstacleSide = random.nextBoolean() ? 1 : -1;
            obstacleBypassTicks = obstacleBypassDuration;
            direction = obstacleSide;
            if (owner.onGround() && availableLocomotion.contains(Locomotion.JUMP)) {
                verticalVelocity = Math.max(current.y, obstacleJumpStrength);
            }
        } else if (obstacleBypassTicks > 0) {
            obstacleBypassTicks--;
            direction = obstacleSide;
        }
        if (!owner.horizontalCollision && command.locomotion() == Locomotion.JUMP
                && owner.onGround() && situation.targetAttacking()) {
            verticalVelocity = Math.max(current.y, obstacleJumpStrength);
        }

        Vec3 desiredDirection = toward.scale(radial).add(side.scale(lateral * direction));
        if (desiredDirection.lengthSqr() > 1.0E-5D) desiredDirection = desiredDirection.normalize();
        double alpha = Mth.clamp(response * (situation.targetRecovering() ? 1.2D : 1.0D), 0.0D, 1.0D);
        Vec3 currentHorizontal = current.multiply(1.0D, 0.0D, 1.0D);
        Vec3 currentDirection = currentHorizontal.lengthSqr() > 1.0E-5D
                ? currentHorizontal.normalize() : desiredDirection;
        Vec3 steeredDirection = currentDirection.scale(1.0D - alpha)
                .add(desiredDirection.scale(alpha));
        if (steeredDirection.lengthSqr() > 1.0E-5D) steeredDirection = steeredDirection.normalize();

        // Travel applies ground/air drag after this controller runs; compensate so the
        // requested speed is the actual next-tick movement instead of decaying to a crawl.
        double physicalSpeed = speed * mobilityScale * abilityScale;
        double drag = horizontalDrag(owner);
        if (style.faceMovement() && desiredDirection.lengthSqr() > 1.0E-5D) {
            float desiredYaw = (float) (Mth.atan2(desiredDirection.z, desiredDirection.x) * (180.0D / Math.PI)) - 90.0F;
            float yaw = Mth.approachDegrees(owner.getYRot(), desiredYaw, style.turnRate());
            owner.setYRot(yaw);
            owner.setYBodyRot(yaw);
            owner.setYHeadRot(yaw);
            float diff = Math.abs(Mth.wrapDegrees(desiredYaw - yaw));
            double alignment = 1.0D - Mth.clamp((diff - 25.0F) / 65.0F, 0.0F, 1.0F) * (1.0D - style.minTurnSpeed());
            double yawRad = Math.toRadians(yaw);
            Vec3 forward = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
            Vec3 headingMovement = forward.scale(physicalSpeed * alignment / drag);
            owner.setDeltaMovement(headingMovement.x, verticalVelocity, headingMovement.z);
            return;
        }
        Vec3 nextMovement = steeredDirection.scale(physicalSpeed / drag);
        owner.setDeltaMovement(nextMovement.x, verticalVelocity, nextMovement.z);
        face(owner, toward, situation.targetAttacking() ? 18.0F : 12.0F);
    }

    public void stop(LivingEntity owner, double damping) {
        Vec3 velocity = owner.getDeltaMovement();
        owner.setDeltaMovement(velocity.x * damping, velocity.y, velocity.z * damping);
    }

    public void reset() {
        strafeSwitchTicks = 0;
        strafeDirection = 1;
        obstacleBypassTicks = 0;
        obstacleSide = 1;
        threatWasActive = false;
        heldMode = Locomotion.WALK;
        heldIntent = null;
        holdTicks = 0;
    }

    public static void face(LivingEntity entity, Vec3 direction, float maxTurn) {
        if (direction.horizontalDistanceSqr() < 1.0E-5D) return;
        float desired = (float)(Mth.atan2(direction.z, direction.x) * (180.0D / Math.PI)) - 90.0F;
        float yaw = Mth.approachDegrees(entity.getYRot(), desired, maxTurn);
        entity.setYRot(yaw);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
    }

    public static double horizontalDrag(LivingEntity entity) {
        if (entity.isInWater()) return 0.8D;
        if (entity.isInLava()) return 0.5D;
        if (entity.onGround()) {
            var groundPos = entity.getOnPos();
            double blockFriction = entity.level().getBlockState(groundPos)
                    .getFriction(entity.level(), groundPos, entity);
            return Mth.clamp(blockFriction * 0.91D, 0.25D, 0.98D);
        }
        return 0.91D;
    }
}
