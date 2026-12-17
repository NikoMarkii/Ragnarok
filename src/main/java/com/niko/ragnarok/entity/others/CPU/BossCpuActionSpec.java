package com.niko.ragnarok.entity.others.CPU;

import com.niko.ragnarok.entity.others.CPU.BossCpuResourceSystem.Cooldown;

/**
 * Declarative description of what an action costs and how it behaves. Adapters may override
 * {@link BossCpuAdapter#spec} per boss; the brain scores every boss identically from these specs.
 * Resource cost is a fraction (0..1) of the resource capacity; the adapter performs the real spend.
 */
public record BossCpuActionSpec(
        Category category,
        int priority,
        double minRange,
        double maxRange,
        /** Ticks the arbiter keeps the action before it may be replaced (movement/recover only). */
        int commitTicks,
        /** Endlag after the action finishes; only defensive emergencies may cancel it. */
        int recoveryTicks,
        boolean interruptible,
        /** True for state-like actions executed every tick (movement, recover, wait). */
        boolean continuous,
        double resourceCost,
        /** Blocks/tick for lead aiming; 0 means hitscan/instant. */
        double projectileSpeed,
        boolean needsLineOfSight,
        Cooldown cooldown) {

    public enum Category { OFFENSE, SUPPORT, DEFENSE, MOVEMENT, IDLE }

    public static final int P_IDLE = 0;
    public static final int P_MOVE = 10;
    public static final int P_SUPPORT = 20;
    public static final int P_OFFENSE = 30;
    public static final int P_DEFENSE = 40;
    public static final int P_RECOVER = 50;

    public BossCpuActionSpec withRange(double min, double max) {
        return new BossCpuActionSpec(category, priority, min, max, commitTicks, recoveryTicks, interruptible,
                continuous, resourceCost, projectileSpeed, needsLineOfSight, cooldown);
    }

    public BossCpuActionSpec withRecovery(int ticks) {
        return new BossCpuActionSpec(category, priority, minRange, maxRange, commitTicks, ticks, interruptible,
                continuous, resourceCost, projectileSpeed, needsLineOfSight, cooldown);
    }

    public BossCpuActionSpec withCost(double fraction) {
        return new BossCpuActionSpec(category, priority, minRange, maxRange, commitTicks, recoveryTicks,
                interruptible, continuous, fraction, projectileSpeed, needsLineOfSight, cooldown);
    }

    public BossCpuActionSpec withCooldown(Cooldown next) {
        return new BossCpuActionSpec(category, priority, minRange, maxRange, commitTicks, recoveryTicks,
                interruptible, continuous, resourceCost, projectileSpeed, needsLineOfSight, next);
    }

    public boolean usable(BossCpuSituation situation, BossCpuResourceSystem resources) {
        if (cooldown != null && !resources.ready(cooldown)) return false;
        if (needsLineOfSight && !situation.lineOfSight()) return false;
        return resourceCost <= 0.0D
                || (!resources.recoveryRequired() && situation.resourceFraction() >= resourceCost);
    }

    public static BossCpuActionSpec defaultFor(BossCpuAction action, BossCpuProfile p) {
        double melee = p.meleeRange();
        double pref = p.preferredRange();
        double scan = p.scanRange();
        Category o = Category.OFFENSE;
        Category m = Category.MOVEMENT;
        return switch (action) {
            case MELEE -> new BossCpuActionSpec(o, P_OFFENSE, 0.0D, melee, 0, 10, false, false,
                    0.0D, 0.0D, true, Cooldown.ATTACK);
            case RANGED -> new BossCpuActionSpec(o, P_OFFENSE, melee * 0.5D, scan, 0, 8, false, false,
                    0.0D, 1.6D, true, Cooldown.RANGED);
            case MAGIC -> new BossCpuActionSpec(o, P_OFFENSE, 0.0D, scan, 0, 14, false, false,
                    0.0D, 1.2D, true, Cooldown.SPECIAL);
            case AREA_ATTACK -> new BossCpuActionSpec(o, P_OFFENSE, 0.0D, Math.max(melee * 1.5D, pref * 1.5D),
                    0, 20, false, false, 0.0D, 0.0D, false, Cooldown.SPECIAL);
            case SUMMON -> new BossCpuActionSpec(Category.SUPPORT, P_SUPPORT, 0.0D, scan, 0, 24, false, false,
                    0.0D, 0.0D, false, Cooldown.SPECIAL);
            case BOOST -> new BossCpuActionSpec(m, P_MOVE + 5, pref * 1.2D, scan, 0, 0, true, false,
                    0.15D, 0.0D, false, null);
            case JUMP, TELEPORT, FLY -> new BossCpuActionSpec(m, P_MOVE + 5, 0.0D, scan, 0, 0, true, false,
                    0.0D, 0.0D, false, null);
            case EVADE -> new BossCpuActionSpec(Category.DEFENSE, P_DEFENSE, 0.0D, scan, 0, 6, false, false,
                    0.12D, 0.0D, false, Cooldown.EVADE);
            case BACKSTEP -> new BossCpuActionSpec(Category.DEFENSE, P_DEFENSE, 0.0D, melee * 1.2D, 0, 4,
                    false, false, 0.08D, 0.0D, false, Cooldown.BACKSTEP);
            case RECOVER -> new BossCpuActionSpec(Category.DEFENSE, P_RECOVER, 0.0D, scan, 20, 0, false, true,
                    0.0D, 0.0D, false, null);
            case APPROACH, ORBIT -> new BossCpuActionSpec(m, P_MOVE, 0.0D, scan, 8, 0, true, true,
                    0.0D, 0.0D, false, null);
            case RETREAT -> new BossCpuActionSpec(m, P_MOVE, 0.0D, scan, 12, 0, true, true,
                    0.0D, 0.0D, false, null);
            case WAIT, CONTINUE_ACTION -> new BossCpuActionSpec(Category.IDLE, P_IDLE, 0.0D, scan, 0, 0,
                    true, true, 0.0D, 0.0D, false, null);
        };
    }
}