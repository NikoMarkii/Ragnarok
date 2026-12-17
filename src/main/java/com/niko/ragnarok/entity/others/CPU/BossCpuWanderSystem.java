package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Idle behavior while there is no target: pause, pick a waypoint around a home anchor, turn toward it,
 * then walk forward. No Navigation/Pathfinding: direct velocity control, ledge/liquid probing and
 * stuck detection. Bosses walk where they face, so forward-only walk animations look right.
 */
public final class BossCpuWanderSystem {
    /** @param radius max distance from the anchor; @param speed blocks/tick; @param turnRate degrees/tick. */
    public record Settings(double radius, double speed, float turnRate, double jumpStrength,
                           int minPauseTicks, int maxPauseTicks) {}

    private enum State { PAUSE, WALK }

    private Vec3 anchor;
    private Vec3 waypoint;
    private State state = State.PAUSE;
    private int timer = 20;
    private int stuckTicks;

    public Vec3 anchor() { return anchor; }
    public void setAnchor(Vec3 value) { anchor = value; }
    public void anchorIfAbsent(Vec3 value) { if (anchor == null) anchor = value; }

    /** Call when combat starts so a stale waypoint is not resumed later. */
    public void interrupt() {
        state = State.PAUSE;
        waypoint = null;
        timer = 10;
        stuckTicks = 0;
    }

    public void reset() {
        interrupt();
        anchor = null;
    }

    /** Returns true while the boss is actively walking. */
    public boolean tick(LivingEntity owner, Settings s) {
        anchorIfAbsent(owner.position());
        RandomSource random = owner.getRandom();

        if (state == State.PAUSE) {
            Vec3 v = owner.getDeltaMovement();
            owner.setDeltaMovement(0.0D, v.y, 0.0D);
            if (--timer <= 0) pickWaypoint(owner, s, random);
            return false;
        }

        Vec3 delta = waypoint.subtract(owner.position()).multiply(1.0D, 0.0D, 1.0D);
        if (delta.lengthSqr() < 2.25D || --timer <= 0) {
            enterPause(owner, s, random);
            return false;
        }

        double verticalVelocity = owner.getDeltaMovement().y;
        if (owner.horizontalCollision) {
            if (++stuckTicks > 25) {
                enterPause(owner, s, random);
                return false;
            }
            if (owner.onGround()) verticalVelocity = Math.max(verticalVelocity, s.jumpStrength());
        } else if (stuckTicks > 0) {
            stuckTicks--;
        }

        Vec3 direction = delta.normalize();
        if (!hasGround(owner, owner.position().add(direction.scale(owner.getBbWidth() * 0.5D + 2.0D)))) {
            enterPause(owner, s, random);
            return false;
        }

        float desiredYaw = (float) (Mth.atan2(direction.z, direction.x) * (180.0D / Math.PI)) - 90.0F;
        float yaw = Mth.approachDegrees(owner.getYRot(), desiredYaw, s.turnRate());
        owner.setYRot(yaw);
        owner.setYBodyRot(yaw);
        owner.setYHeadRot(yaw);

        // Turn first, walk once roughly aligned.
        float diff = Math.abs(Mth.wrapDegrees(desiredYaw - yaw));
        double alignment = 1.0D - Mth.clamp((diff - 20.0F) / 50.0F, 0.0F, 1.0F);
        double yawRad = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
        Vec3 next = forward.scale(s.speed() * alignment / BossCpuMovementSystem.horizontalDrag(owner));
        owner.setDeltaMovement(next.x, verticalVelocity, next.z);
        return alignment > 0.3D;
    }

    private void enterPause(LivingEntity owner, Settings s, RandomSource random) {
        Vec3 velocity = owner.getDeltaMovement();
        owner.setDeltaMovement(0.0D, velocity.y, 0.0D);
        state = State.PAUSE;
        waypoint = null;
        stuckTicks = 0;
        int span = Math.max(1, s.maxPauseTicks() - s.minPauseTicks());
        timer = s.minPauseTicks() + random.nextInt(span);
    }

    private void pickWaypoint(LivingEntity owner, Settings s, RandomSource random) {
        Vec3 position = owner.position();
        double fromAnchor = horizontalDistance(position, anchor);
        for (int attempt = 0; attempt < 6; attempt++) {
            Vec3 candidate;
            if (fromAnchor > s.radius() * 0.8D) {
                double angle = random.nextDouble() * Math.PI * 2.0D;
                double spread = s.radius() * 0.3D * random.nextDouble();
                candidate = anchor.add(Math.cos(angle) * spread, 0.0D, Math.sin(angle) * spread);
            } else {
                double angle = random.nextDouble() * Math.PI * 2.0D;
                double length = 4.0D + random.nextDouble() * Math.max(0.0D, s.radius() - 4.0D);
                candidate = position.add(Math.cos(angle) * length, 0.0D, Math.sin(angle) * length);
                if (horizontalDistance(candidate, anchor) > s.radius()) continue;
            }
            Vec3 first = position.add(candidate.subtract(position).scale(0.5D));
            if (!hasGround(owner, candidate) || !hasGround(owner, first)) continue;
            waypoint = candidate;
            state = State.WALK;
            stuckTicks = 0;
            double length = horizontalDistance(position, candidate);
            timer = (int) (length / Math.max(0.02D, s.speed()) * 1.5D) + 20;
            return;
        }
        enterPause(owner, s, random);
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** True if there is solid, non-liquid ground within a few blocks below the point (or a step to climb). */
    private static boolean hasGround(LivingEntity owner, Vec3 point) {
        Level level = owner.level();
        BlockPos feet = BlockPos.containing(point.x, owner.getY() + 0.1D, point.z);
        for (int i = 0; i <= 4; i++) {
            BlockPos pos = feet.below(i);
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) return false;
            if (!state.getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }
}
