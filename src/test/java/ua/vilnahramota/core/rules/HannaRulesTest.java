package ua.vilnahramota.core.rules;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.state.Scales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Перевірка балансу з TECH_SPEC 1.4: день виселення залежить від старту й допомоги вдома. */
class HannaRulesTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    @ParameterizedTest
    @CsvSource({"100, 13", "80, 10", "60, 8", "40, 5"})
    void evictionDayWithoutHelp(int start, int expectedDay) {
        assertEquals(expectedDay, evictionDay(start, false));
    }

    @ParameterizedTest
    @CsvSource({"100, 20", "80, 16", "60, 12", "40, 8"})
    void evictionDayWithHelpEveryDay(int start, int expectedDay) {
        assertEquals(expectedDay, evictionDay(start, true));
    }

    @Test
    void atMostThreePerDay() {
        assertEquals(51, HannaRules.afterAction(50, 2));
        assertEquals(50, HannaRules.afterAction(50, 3));
        assertEquals(100, HannaRules.afterAction(100, 0));
    }

    @Test
    void outsideFamilyNothingChanges() {
        HannaRules.Morning morning = HannaRules.morning(Scales.NO_PATIENCE);

        assertEquals(Scales.NO_PATIENCE, morning.patience());
        assertFalse(morning.evicted());
        assertEquals(Scales.NO_PATIENCE, HannaRules.afterAction(Scales.NO_PATIENCE, 0));
    }

    /** Номер ранку в родині, коли Ганна виселяє героя. */
    private static int evictionDay(int start, boolean helpEveryDay) {
        int patience = start;
        for (int day = 1; day <= 100; day++) {
            HannaRules.Morning morning = HannaRules.morning(patience);
            if (morning.evicted()) {
                return day;
            }
            patience = morning.patience();
            if (helpEveryDay) {
                for (int gained = 0; gained < HannaRules.dailyGainLimit(); gained++) {
                    patience = HannaRules.afterAction(patience, gained);
                }
            }
        }
        throw new AssertionError("Hanna never evicted the hero");
    }
}
