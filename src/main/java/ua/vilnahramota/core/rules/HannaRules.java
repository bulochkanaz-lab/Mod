package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.state.Scales;

/**
 * Терпіння Ганни (TECH_SPEC 6.8): щоранку −8, за день можна повернути до 3
 * (їжа +1, робота по дому +1, гра із Сонею +1). На нулі Ганна виселяє героя.
 * Баланс: пізніше винести в balance.json (М2).
 */
public final class HannaRules {
    public static final int MORNING_LOSS = 8;
    public static final int DAILY_GAIN_LIMIT = 3;
    public static final int ACTION_GAIN = 1;

    private HannaRules() {
    }

    public record Morning(int patience, boolean evicted) {
    }

    public static Morning morning(int patience) {
        if (patience == Scales.NO_PATIENCE) {
            return new Morning(Scales.NO_PATIENCE, false);
        }
        int next = ScaleRules.clamp((long) patience - MORNING_LOSS);
        return new Morning(next, next == ScaleRules.MIN);
    }

    /** Одна дія вдома. gainedToday: скільки терпіння вже повернуто сьогодні. */
    public static int afterAction(int patience, int gainedToday) {
        if (patience == Scales.NO_PATIENCE || gainedToday >= DAILY_GAIN_LIMIT) {
            return patience;
        }
        return ScaleRules.clamp((long) patience + ACTION_GAIN);
    }
}
