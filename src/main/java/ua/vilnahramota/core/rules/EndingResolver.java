package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.state.Chest;
import ua.vilnahramota.core.state.Wish;

/** П'ять кінцівок (TECH_SPEC 6.13). Пороги з balance.json, розділ "ending". */
public final class EndingResolver {
    public enum Ending { FREE_CHARTER, GOLDEN_CAGE, KRUK_CITY, FOREVER_NOBODYS, MAYOR_DONKEY }

    private EndingResolver() {
    }

    public record Facts(boolean arrested, boolean recipeSold, Chest chest, int respect,
                        int trust, Wish wish, int carrots, boolean donkeyOnBallot) {}

    public static Ending resolve(Facts f) {
        if (f.arrested()) return Ending.FOREVER_NOBODYS;
        if (f.recipeSold()) return Ending.GOLDEN_CAGE;
        if (f.chest() != Chest.SAVED) return Ending.KRUK_CITY;
        if (f.carrots() >= Balance.current().ending().donkeyMeetings() && f.donkeyOnBallot()) return Ending.MAYOR_DONKEY;
        return withoutJoke(f);
    }

    /** Кінцівка, яку гравець бачить після жарту з ослом (Б20). */
    public static Ending withoutJoke(Facts f) {
        Balance.Endings ending = Balance.current().ending();
        boolean earned = f.respect() >= ending.respect() && f.trust() >= ending.trust();
        return earned && f.wish() == Wish.CHANGE_LAW ? Ending.FREE_CHARTER : Ending.GOLDEN_CAGE;
    }
}
