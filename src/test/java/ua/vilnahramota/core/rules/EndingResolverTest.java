package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.rules.EndingResolver.Ending;
import ua.vilnahramota.core.rules.EndingResolver.Facts;
import ua.vilnahramota.core.state.Chest;
import ua.vilnahramota.core.state.Wish;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** П'ять кінцівок і Б20 (TECH_SPEC 6.13). */
class EndingResolverTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    /** Скриню врятовано, повага й довіра на порозі, просили змінити закон. */
    private static final Facts BEST = new Facts(false, false, Chest.SAVED, 70, 60, Wish.CHANGE_LAW, 0, false);

    @Test
    void freeCharterNeedsEverything() {
        assertEquals(Ending.FREE_CHARTER, EndingResolver.resolve(BEST));
    }

    @Test
    void missingRespectTrustOrLawGivesGoldenCage() {
        assertEquals(Ending.GOLDEN_CAGE, EndingResolver.resolve(with(69, 60, Wish.CHANGE_LAW)));
        assertEquals(Ending.GOLDEN_CAGE, EndingResolver.resolve(with(70, 59, Wish.CHANGE_LAW)));
        assertEquals(Ending.GOLDEN_CAGE, EndingResolver.resolve(with(100, 100, Wish.TITLE)));
        assertEquals(Ending.GOLDEN_CAGE, EndingResolver.resolve(with(100, 100, Wish.GOLD)));
    }

    @Test
    void soldRecipeGivesGoldenCage() {
        Facts sold = new Facts(false, true, Chest.SAVED, 100, 100, Wish.CHANGE_LAW, 6, true);

        assertEquals(Ending.GOLDEN_CAGE, EndingResolver.resolve(sold));
    }

    @Test
    void lostChestGivesKrukCity() {
        for (Chest chest : new Chest[]{Chest.IDLE, Chest.STOLEN, Chest.LOST}) {
            Facts facts = new Facts(false, false, chest, 100, 100, Wish.CHANGE_LAW, 6, true);
            assertEquals(Ending.KRUK_CITY, EndingResolver.resolve(facts));
        }
    }

    @Test
    void arrestBeatsEverything() {
        Facts arrested = new Facts(true, true, Chest.SAVED, 100, 100, Wish.CHANGE_LAW, 6, true);

        assertEquals(Ending.FOREVER_NOBODYS, EndingResolver.resolve(arrested));
    }

    @Test
    void sixCarrotsAndDonkeyOnBallotThenRealEnding() {
        Facts donkey = new Facts(false, false, Chest.SAVED, 70, 60, Wish.CHANGE_LAW, 6, true);

        assertEquals(Ending.MAYOR_DONKEY, EndingResolver.resolve(donkey));
        assertEquals(Ending.FREE_CHARTER, EndingResolver.withoutJoke(donkey));
    }

    @Test
    void fiveCarrotsAreNotEnoughForTheDonkey() {
        Facts fiveCarrots = new Facts(false, false, Chest.SAVED, 70, 60, Wish.CHANGE_LAW, 5, true);
        Facts noBallot = new Facts(false, false, Chest.SAVED, 70, 60, Wish.CHANGE_LAW, 6, false);

        assertEquals(Ending.FREE_CHARTER, EndingResolver.resolve(fiveCarrots));
        assertEquals(Ending.FREE_CHARTER, EndingResolver.resolve(noBallot));
    }

    private static Facts with(int respect, int trust, Wish wish) {
        return new Facts(false, false, Chest.SAVED, respect, trust, wish, 0, false);
    }
}
