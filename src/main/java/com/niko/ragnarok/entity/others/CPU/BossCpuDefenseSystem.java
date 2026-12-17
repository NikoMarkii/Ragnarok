package com.niko.ragnarok.entity.others.CPU;

import java.util.List;

import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.clamp01;
import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.smooth;

/**
 * Reaction-based defense scored as utility. It only reacts to observed telegraphs, hits and projectiles;
 * the difficulty's reaction delay applies to projectile threats, and telegraphs are already delayed by
 * the situation system. Counter-attacks emerge from the "opening" the predictor reports after an evade.
 */
public final class BossCpuDefenseSystem {
    private int consecutiveEvades;
    private int evadeChainTicks;
    private int perceivedThreatTicks;

    public void tick() {
        if (evadeChainTicks > 0 && --evadeChainTicks == 0) consecutiveEvades = 0;
    }

    public void evaluate(BossCpuBrain.Context c, List<BossCpuBrain.Option> out) {
        BossCpuSituation s = c.situation();
        BossCpuProfile p = c.profile();
        BossCpuPrediction pr = c.prediction();
        BossCpuResourceSystem r = c.resources();

        if (c.available().contains(BossCpuAction.RECOVER)
                && (r.recoveryRequired() || s.resourceFraction() <= 0.0D)) {
            out.add(new BossCpuBrain.Option(BossCpuAction.RECOVER, 2.0D, "resource depleted"));
        }

        double urgency = 0.0D;
        if (s.attackTelegraph()) {
            double pressure = 1.0D - smooth(pr.threatEtaTicks(), 2.0D, 24.0D);
            urgency = (0.55D + 0.4D * pr.threatConfidence()) * (0.65D + 0.35D * pressure);
        }
        if (s.incomingThreat()) {
            if (++perceivedThreatTicks > p.difficulty().reactionDelayTicks()) {
                urgency = Math.max(urgency, 0.78D);
            }
        } else {
            perceivedThreatTicks = 0;
        }
        if (s.recentHitReaction()) urgency = Math.max(urgency, 0.45D);

        if (urgency > 0.0D && c.available().contains(BossCpuAction.EVADE)) {
            BossCpuActionSpec spec = c.specs().apply(BossCpuAction.EVADE);
            if (spec.usable(s, r)) {
                double fatigue = 1.0D - Math.min(0.65D, consecutiveEvades * 0.18D);
                double chance = clamp01(p.dodgeFrequency() * p.difficulty().defenseScale() * fatigue);
                out.add(new BossCpuBrain.Option(BossCpuAction.EVADE,
                        urgency * (0.3D + 0.7D * chance), "react to threat"));
            }
        }

        if (c.available().contains(BossCpuAction.BACKSTEP)) {
            BossCpuActionSpec spec = c.specs().apply(BossCpuAction.BACKSTEP);
            if (spec.usable(s, r)) {
                double closeness = 1.0D - smooth(s.distance(), spec.maxRange() * 0.4D, spec.maxRange());
                double pressure = Math.max(urgency * 0.7D, s.targetAttacking() ? 0.5D : 0.0D);
                double hpNeed = 0.4D + 0.6D * (1.0D - s.healthFraction());
                double score = closeness * pressure * hpNeed
                        * clamp01(p.defense() * p.difficulty().decisionAccuracy()) * 1.2D;
                if (score > 0.0D) out.add(new BossCpuBrain.Option(BossCpuAction.BACKSTEP, score, "create space"));
            }
        }
    }

    public void recordEvade() {
        consecutiveEvades++;
        evadeChainTicks = 60;
    }

    public void reset() {
        consecutiveEvades = 0;
        evadeChainTicks = 0;
        perceivedThreatTicks = 0;
    }
}