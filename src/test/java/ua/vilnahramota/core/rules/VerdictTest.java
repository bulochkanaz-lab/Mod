package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.state.Treasurer;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Вирок за очками (TECH_SPEC 6.5, таблиця «Вирок» сценарію). */
class VerdictTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    @Test
    void scoreGivesVerdict() {
        assertEquals(Verdict.QUARRY, Verdict.of(0));
        assertEquals(Verdict.QUARRY, Verdict.of(1));
        assertEquals(Verdict.RELEASED, Verdict.of(2));
        assertEquals(Verdict.ACQUITTED, Verdict.of(3));
        assertEquals(Verdict.ACQUITTED_AND_ARREST, Verdict.of(4));
    }

    @Test
    void verdictSetsHannaPatienceAndRespect() {
        assertEquals(100, Verdict.ACQUITTED_AND_ARREST.hannaPatience());
        assertEquals(20, Verdict.ACQUITTED_AND_ARREST.respect());
        assertEquals(80, Verdict.ACQUITTED.hannaPatience());
        assertEquals(15, Verdict.ACQUITTED.respect());
        assertEquals(60, Verdict.RELEASED.hannaPatience());
        assertEquals(10, Verdict.RELEASED.respect());
        assertEquals(40, Verdict.QUARRY.hannaPatience());
        assertEquals(0, Verdict.QUARRY.respect());
    }

    @Test
    void treasurerFate() {
        assertEquals(Treasurer.ARRESTED, Verdict.ACQUITTED_AND_ARREST.treasurer());
        assertEquals(Treasurer.FLED, Verdict.ACQUITTED.treasurer());
        assertEquals(Treasurer.FREE, Verdict.RELEASED.treasurer());
        assertEquals(Treasurer.FREE, Verdict.QUARRY.treasurer());
    }
}
