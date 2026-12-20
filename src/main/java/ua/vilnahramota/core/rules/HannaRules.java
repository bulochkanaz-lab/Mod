package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.state.Scales;

/**
 * Терпіння Ганни (TECH_SPEC 6.8): щоранку −8, за день можна повернути до 3
 * (їжа +1, робота по дому +1, гра із Сонею +1). На нулі Ганна виселяє героя.
 * Числа з balance.json, розділ "hanna".
 */
public final class HannaRules {
    private HannaRules() {
    }

    public record Morning(int patience, boolean evicted) {
    }

    /** Скільки терпіння можна повернути за один день. */
    public static int dailyGainLimit() {
        return hanna().dailyGainLimit();
    }

    public static Morning morning(int patience) {
        if (patience == Scales.NO_PATIENCE) {
            return new Morning(Scales.NO_PATIENCE, false);
        }
        int next = ScaleRules.clamp((long) patience - hanna().morningLoss());
        return new Morning(next, next == ScaleRules.MIN);
    }

    /** Одна дія вдома. gainedToday: скільки терпіння вже повернуто сьогодні. */
    public static int afterAction(int patience, int gainedToday) {
        if (patience == Scales.NO_PATIENCE || gainedToday >= dailyGainLimit()) {
            return patience;
        }
        return ScaleRules.clamp((long) patience + hanna().actionGain());
    }

    private static Balance.Hanna hanna() {
        return Balance.current().hanna();
    }
}
