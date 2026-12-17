package com.niko.ragnarok.entity.others.CPU;

import java.util.List;
import java.util.function.Function;

/**
 * Keeps decisions stable: commitment, priority-based interruption, hysteresis for movement,
 * repetition tracking and post-action endlag (硬直). Movement, attack, evade and recovery can
 * therefore never fight over the same tick.
 */
public final class BossCpuActionArbiter {
    private BossCpuAction current;
    private int commit;
    private int pendingRecovery;
    private int recovery;
    private BossCpuAction lastOffense;
    private int offenseRepeat;

    /** Call every tick. While the adapter's own animation lock is active, timers are paused. */
    public void tick(boolean adapterLocked) {
        if (adapterLocked) return;
        if (pendingRecovery > 0) {
            recovery = pendingRecovery;
            pendingRecovery = 0;
        } else if (recovery > 0) {
            recovery--;
        }
        if (commit > 0) commit--;
    }

    public boolean inRecovery() { return recovery > 0; }

    /** Multiplier (<=1) that discourages spamming the same offensive action. */
    public double offenseRepeatFactor(BossCpuAction action) {
        if (action != lastOffense) return 1.0D;
        return Math.max(0.5D, Math.pow(0.88D, offenseRepeat + 1));
    }

    public BossCpuBrain.Decision arbitrate(List<BossCpuBrain.Option> options,
                                           Function<BossCpuAction, BossCpuActionSpec> specs) {
        BossCpuBrain.Option best = null;
        for (BossCpuBrain.Option option : options) {
            if (best == null || option.score() > best.score()) best = option;
        }
        if (best == null) best = new BossCpuBrain.Option(BossCpuAction.WAIT, 0.0D, "none");
        BossCpuActionSpec bestSpec = specs.apply(best.action());

        if (recovery > 0) {
            if (bestSpec.priority() >= BossCpuActionSpec.P_DEFENSE && best.score() >= 0.9D) {
                recovery = 0; // emergency cancel of endlag
            } else {
                return new BossCpuBrain.Decision(BossCpuAction.WAIT, 0.0D, "recovery", false);
            }
        }

        BossCpuBrain.Option chosen = best;
        BossCpuBrain.Option cur = current == null ? null : find(options, current);
        if (cur != null && best.action() != current) {
            BossCpuActionSpec curSpec = specs.apply(current);
            if (commit > 0) {
                boolean override = curSpec.interruptible()
                        && ((bestSpec.priority() > curSpec.priority() && best.score() >= 0.45D)
                        || best.score() > cur.score() * 1.3D + 0.08D);
                if (!override) chosen = cur;
            } else if (curSpec.continuous() && best.score() < cur.score() * 1.08D) {
                chosen = cur; // hysteresis for movement-like states
            }
        }

        BossCpuActionSpec spec = specs.apply(chosen.action());
        boolean continuing = chosen.action() == current && spec.continuous();
        if (!continuing) start(chosen.action(), spec);
        return new BossCpuBrain.Decision(chosen.action(), chosen.score(), chosen.reason(), !continuing);
    }

    public void clearCommitment() {
        current = null;
        commit = 0;
        pendingRecovery = 0;
        recovery = 0;
    }

    public void reset() {
        clearCommitment();
        lastOffense = null;
        offenseRepeat = 0;
    }

    private void start(BossCpuAction action, BossCpuActionSpec spec) {
        if (spec.category() == BossCpuActionSpec.Category.OFFENSE) {
            offenseRepeat = action == lastOffense ? offenseRepeat + 1 : 0;
            lastOffense = action;
        }
        current = action;
        commit = spec.commitTicks();
        pendingRecovery = spec.recoveryTicks();
    }

    private static BossCpuBrain.Option find(List<BossCpuBrain.Option> options, BossCpuAction action) {
        for (BossCpuBrain.Option option : options) if (option.action() == action) return option;
        return null;
    }
}
