package com.niko.ragnarok.entity.others.CPU;

import java.util.List;

import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.clamp01;
import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.combine;
import static com.niko.ragnarok.entity.others.CPU.BossCpuUtility.smooth;

/**
 * Scores active capabilities (melee, ranged, magic, area, summon, boost) with utility considerations:
 * range fit, learned hit probability, aggression drive, resource fit, and punish windows from prediction.
 * It never assumes a weapon or damage type; specs come from the adapter.
 */
public final class BossCpuCombatSystem {
    private static final BossCpuAction[] ACTIVE = {
            BossCpuAction.MELEE, BossCpuAction.RANGED, BossCpuAction.MAGIC,
            BossCpuAction.AREA_ATTACK, BossCpuAction.SUMMON, BossCpuAction.BOOST
    };

    public void evaluate(BossCpuBrain.Context c, List<BossCpuBrain.Option> out) {
        BossCpuSituation s = c.situation();
        BossCpuProfile p = c.profile();
        BossCpuPrediction pr = c.prediction();
        double drive = clamp01(p.aggression() * p.attackFrequency() * p.difficulty().attackScale()
                * (1.0D + 0.12D * c.phase()));
        double opening = pr.opening();

        for (BossCpuAction action : ACTIVE) {
            if (!c.available().contains(action)) continue;
            BossCpuActionSpec spec = c.specs().apply(action);
            if (!spec.usable(s, c.resources())) continue;

            double range = BossCpuUtility.band(s.distance(), spec.minRange(), spec.maxRange(), 1.5D);
            if (range <= 0.0D) continue;
            boolean offense = spec.category() == BossCpuActionSpec.Category.OFFENSE;
            double hit = offense
                    ? 0.25D + 0.75D * clamp01(c.hitRate().applyAsDouble(action) + 0.35D * opening) : 1.0D;
            double want = 0.35D + 0.65D * drive;
            double resource = resourceFit(spec, s, p);

            double score = style(action, s, p, c) * combine(range, hit, want, resource);
            if (offense) score *= 1.0D + 0.6D * opening;
            if (score > 0.0D) out.add(new BossCpuBrain.Option(action, score, reason(action, opening)));
        }
    }

    public void reset() {}

    private static double resourceFit(BossCpuActionSpec spec, BossCpuSituation s, BossCpuProfile p) {
        double fit = spec.resourceCost() <= 0.0D ? 1.0D
                : smooth(s.resourceFraction() - spec.resourceCost(), 0.0D, 0.5D);
        if (spec.resourceCost() > 0.0D && s.resourceFraction() < p.resourceConservation()) fit *= 0.4D;
        return fit;
    }

    private static double style(BossCpuAction action, BossCpuSituation s, BossCpuProfile p,
                                BossCpuBrain.Context c) {
        double ranged = clamp01(p.rangedPreference());
        double style = switch (action) {
            case MELEE -> 0.55D + 0.45D * (1.0D - ranged);
            case RANGED -> 0.45D + 0.5D * ranged + (s.distance() > p.preferredRange() ? 0.15D : 0.0D);
            case MAGIC -> 0.40D + 0.5D * ranged + 0.05D * c.phase();
            case AREA_ATTACK -> 0.40D + 0.25D * clamp01(p.aggression())
                    + Math.min(0.4D, Math.max(0, s.targetCount() - 1) * 0.15D);
            case SUMMON -> 0.25D + 0.35D * (1.0D - s.healthFraction())
                    + Math.min(0.3D, s.targetCount() * 0.08D);
            case BOOST -> 0.30D + 0.25D * clamp01(p.mobilityPreference())
                    + (s.targetRecovering() ? 0.15D : 0.0D);
            default -> 0.0D;
        };
        if (action == BossCpuAction.RANGED) {
            style *= 0.7D + 0.3D * smooth(s.distance(), p.meleeRange() * 0.5D, p.preferredRange());
        }
        return clamp01(style);
    }

    private static String reason(BossCpuAction action, double opening) {
        return opening > 0.5D ? action + " (punish)" : action.toString();
    }
}
