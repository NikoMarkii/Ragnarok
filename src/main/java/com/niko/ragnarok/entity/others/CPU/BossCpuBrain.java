package com.niko.ragnarok.entity.others.CPU;

import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.clamp01;
import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.smooth;

/**
 * Combat Brain: gathers scored options from the combat, defense and movement modules (utility AI),
 * using predictions (predictive AI), then lets the arbiter commit to one non-conflicting action.
 */
public final class BossCpuBrain {
    public record Context(BossCpuSituation situation, BossCpuPrediction prediction, BossCpuProfile profile,
                          Set<BossCpuAction> available,
                          Function<BossCpuAction, BossCpuActionSpec> specs,
                          BossCpuResourceSystem resources,
                          ToDoubleFunction<BossCpuAction> hitRate, int phase) {}

    public record Option(BossCpuAction action, double score, String reason) {}

    /** {@code fresh} is true when the action starts now; false when a continuing state is re-confirmed. */
    public record Decision(BossCpuAction action, double score, String reason, boolean fresh) {}

    private final BossCpuCombatSystem combat = new BossCpuCombatSystem();
    private final BossCpuDefenseSystem defense = new BossCpuDefenseSystem();
    private final BossCpuActionArbiter arbiter = new BossCpuActionArbiter();
    private final List<Option> scratch = new ArrayList<>();

    public void tick(boolean adapterLocked) {
        arbiter.tick(adapterLocked);
        defense.tick();
    }

    public Decision decide(Context c, RandomSource random) {
        scratch.clear();
        combat.evaluate(c, scratch);
        defense.evaluate(c, scratch);
        evaluateMovement(c, scratch);
        scratch.add(new Option(BossCpuAction.WAIT, 0.04D, "idle"));

        BossCpuProfile p = c.profile();
        double noise = p.unpredictability() * p.difficulty().scoreNoise()
                + (1.0D - p.difficulty().decisionAccuracy()) * 0.25D;
        List<Option> adjusted = new ArrayList<>(scratch.size());
        for (Option option : scratch) {
            double score = option.score();
            if (c.specs().apply(option.action()).category() == BossCpuActionSpec.Category.OFFENSE) {
                score *= arbiter.offenseRepeatFactor(option.action());
            }
            score *= 1.0D + (random.nextDouble() - 0.5D) * 2.0D * noise;
            adjusted.add(new Option(option.action(), score, option.reason()));
        }
        Decision decision = arbiter.arbitrate(adjusted, c.specs());
        if (decision.fresh() && decision.action() == BossCpuAction.EVADE) defense.recordEvade();
        return decision;
    }

    /** Phase transitions drop commitments so the adapter can start phase-specific behavior at once. */
    public void clearCommitment() { arbiter.clearCommitment(); }

    public void reset() {
        defense.reset();
        combat.reset();
        arbiter.reset();
        scratch.clear();
    }

    private static void evaluateMovement(Context c, List<Option> out) {
        BossCpuSituation s = c.situation();
        BossCpuProfile p = c.profile();
        BossCpuPrediction pr = c.prediction();
        double far = smooth(s.distance(), p.preferredRange() * 0.9D, p.preferredRange() * 2.0D);
        boolean punish = s.targetRecovering() || pr.opening() > 0.5D;
        double approach = 0.12D + 0.6D * far
                + (punish && s.distance() > p.meleeRange() ? 0.18D : 0.0D)
                + (pr.intent() == BossCpuPrediction.Intent.RETREATING ? 0.08D : 0.0D);
        double orbit = 0.14D + 0.32D * (1.0D - far) * (1.0D - 0.5D * pr.opening())
                + (s.targetAttacking() ? 0.1D : 0.0D);
        double lowHp = smooth(0.35D - s.healthFraction(), 0.0D, 0.2D);
        double close = 1.0D - smooth(s.distance(), p.meleeRange(), p.preferredRange());
        double retreat = lowHp * close * (1.0D - 0.5D * clamp01(p.aggression())) * 0.9D;
        out.add(new Option(BossCpuAction.APPROACH, approach, "close gap"));
        out.add(new Option(BossCpuAction.ORBIT, orbit, "hold spacing"));
        if (retreat > 0.0D) out.add(new Option(BossCpuAction.RETREAT, retreat, "low hp"));
    }
}
