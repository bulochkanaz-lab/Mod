package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.rules.Economy.Good;
import ua.vilnahramota.core.state.Purse;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EconomyTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    /** Таблиця падіння цін із TECH_SPEC 6.6, дні розділу 5 від 0 до 6. */
    private static final Map<Good, int[]> TABLE_6_6 = Map.of(
            Good.IRON, new int[]{24, 21, 18, 16, 13, 10, 8},
            Good.BREAD, new int[]{16, 14, 12, 10, 8, 6, 5},
            Good.WOOL, new int[]{12, 10, 9, 8, 6, 5, 4},
            Good.DYE, new int[]{8, 7, 6, 5, 4, 3, 3});

    @Test
    void pricesFollowTechSpecTable() {
        TABLE_6_6.forEach((good, prices) -> {
            for (int day = 0; day < prices.length; day++) {
                assertEquals(prices[day], Economy.price(good, day, 0), good + " day " + day);
            }
        });
    }

    @Test
    void afterSixDaysPricesHoldAtFloor() {
        for (Good good : Good.values()) {
            assertEquals(good.floor(), Economy.price(good, 7, 0));
            assertEquals(good.floor(), Economy.price(good, 30, 0));
        }
    }

    @Test
    void beforeChapterFivePricesAreStart() {
        for (Good good : Good.values()) {
            assertEquals(good.start(), Economy.price(good, -1, 0));
        }
    }

    @Test
    void debtFromFiftyHalvesPriceRoundingUp() {
        assertEquals(24, Economy.price(Good.IRON, -1, 49));
        assertEquals(12, Economy.price(Good.IRON, -1, 50));
        assertEquals(2, Economy.price(Good.DYE, 6, 50));
    }

    @Test
    void bestDailyIncomeFallsFrom120To40() {
        assertEquals(120, bestDailyIncome(-1));
        assertEquals(40, bestDailyIncome(6));
    }

    @Test
    void twoBatchesPerGoodPerDay() {
        assertEquals(2, Economy.batchesLeft(Good.IRON, Map.of()));
        assertEquals(1, Economy.batchesLeft(Good.IRON, Map.of("iron", 1)));
        assertEquals(0, Economy.batchesLeft(Good.IRON, Map.of("iron", 2)));
        assertEquals(2, Economy.batchesLeft(Good.BREAD, Map.of("iron", 2)));
    }

    @Test
    void tradeOpensInChapterFour() {
        assertFalse(Economy.tradeOpen(3));
        assertTrue(Economy.tradeOpen(4));
        assertTrue(Economy.tradeOpen(5));
    }

    @Test
    void unpaidPartGoesToDebt() {
        assertEquals(new Purse(0, 15), Economy.charge(new Purse(5, 0), AddressRules.fine()));
        assertEquals(new Purse(10, 10), Economy.charge(new Purse(30, 10), AddressRules.fine()));
    }

    private static int bestDailyIncome(int day) {
        int sum = 0;
        for (Good good : Good.values()) {
            sum += Economy.batchesPerDay() * Economy.price(good, day, 0);
        }
        return sum;
    }
}
