package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.state.Chest;
import ua.vilnahramota.core.state.Wish;

/** П'ять кінцівок (TECH_SPEC 6.13). Баланс: пізніше винести в balance.json (М2). */
public final class EndingResolver {
    public enum Ending { FREE_CHARTER, GOLDEN_CAGE, KRUK_CITY, FOREVER_NOBODYS, MAYOR_DONKEY }

    public static final int RESPECT = 70, TRUST = 60, DONKEY_MEETINGS = 6;

    private EndingResolver() {
    }

    public record Facts(boolean arrested, boolean recipeSold, Chest chest, int respect,
                        int trust, Wish wish, int carrots, boolean donkeyOnBallot) {}

    public static Ending resolve(Facts f) {
        if (f.arrested()) return Ending.FOREVER_NOBODYS;
        if (f.recipeSold()) return Ending.GOLDEN_CAGE;
        if (f.chest() != Chest.SAVED) return Ending.KRUK_CITY;
        if (f.carrots() >= DONKEY_MEETINGS && f.donkeyOnBallot()) return Ending.MAYOR_DONKEY;
        return withoutJoke(f);
    }

    /** Кінцівка, яку гравець бачить після жарту з ослом (Б20). */
    public static Ending withoutJoke(Facts f) {
        boolean earned = f.respect() >= RESPECT && f.trust() >= TRUST;
        return earned && f.wish() == Wish.CHANGE_LAW ? Ending.FREE_CHARTER : Ending.GOLDEN_CAGE;
    }
}
