package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.state.Treasurer;

/** Вирок у справі Тимоша (TECH_SPEC 6.5). Числа з balance.json, розділ "verdicts". */
public enum Verdict {
    QUARRY, RELEASED, ACQUITTED, ACQUITTED_AND_ARREST;

    public static Verdict of(int score) {
        return switch (score) {
            case 4 -> ACQUITTED_AND_ARREST;
            case 3 -> ACQUITTED;
            case 2 -> RELEASED;
            default -> QUARRY;
        };
    }

    /** Початкове терпіння Ганни. */
    public int hannaPatience() {
        return numbers().hannaPatience();
    }

    /** Приріст поваги міста. */
    public int respect() {
        return numbers().respect();
    }

    /** Доля скарбника за таблицею TECH_SPEC 6.5. */
    public Treasurer treasurer() {
        return switch (this) {
            case ACQUITTED_AND_ARREST -> Treasurer.ARRESTED;
            case ACQUITTED -> Treasurer.FLED;
            case RELEASED, QUARRY -> Treasurer.FREE;
        };
    }

    private Balance.VerdictValues numbers() {
        Balance.Verdicts verdicts = Balance.current().verdicts();
        return switch (this) {
            case QUARRY -> verdicts.quarry();
            case RELEASED -> verdicts.released();
            case ACQUITTED -> verdicts.acquitted();
            case ACQUITTED_AND_ARREST -> verdicts.acquittedAndArrest();
        };
    }
}
