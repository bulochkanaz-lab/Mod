package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.state.Treasurer;

/** Вирок у справі Тимоша (TECH_SPEC 6.5). Баланс: пізніше винести в balance.json (М2). */
public enum Verdict {
    QUARRY(40, 0), RELEASED(60, 10), ACQUITTED(80, 15), ACQUITTED_AND_ARREST(100, 20);

    /** Початкове терпіння Ганни та приріст поваги міста. */
    public final int hannaPatience, respect;

    Verdict(int hannaPatience, int respect) {
        this.hannaPatience = hannaPatience;
        this.respect = respect;
    }

    public static Verdict of(int score) {
        return switch (score) {
            case 4 -> ACQUITTED_AND_ARREST;
            case 3 -> ACQUITTED;
            case 2 -> RELEASED;
            default -> QUARRY;
        };
    }

    /** Доля скарбника за таблицею TECH_SPEC 6.5. */
    public Treasurer treasurer() {
        return switch (this) {
            case ACQUITTED_AND_ARREST -> Treasurer.ARRESTED;
            case ACQUITTED -> Treasurer.FLED;
            case RELEASED, QUARRY -> Treasurer.FREE;
        };
    }
}
