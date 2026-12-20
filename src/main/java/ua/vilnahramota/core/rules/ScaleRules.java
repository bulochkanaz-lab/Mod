package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;

/** Шкали записника тримаються в межах від 0 до 100 (сценарій, «Довіра й закони міста»). */
public final class ScaleRules {
    public static final int MIN = 0;
    public static final int MAX = 100;

    private ScaleRules() {
    }

    public static int clamp(long value) {
        return (int) Math.max(MIN, Math.min(MAX, value));
    }

    public static Scales set(Scales scales, Scale scale, int value) {
        return scales.with(scale, clamp(value));
    }

    /** Терпіння Ганни не змінюється, поки герой не живе в родині Тимоша (Scales.NO_PATIENCE). */
    public static Scales add(Scales scales, Scale scale, int delta) {
        int current = scales.get(scale);
        if (scale == Scale.PATIENCE_HANNA && current == Scales.NO_PATIENCE) {
            return scales;
        }
        return scales.with(scale, clamp((long) current + delta));
    }
}
