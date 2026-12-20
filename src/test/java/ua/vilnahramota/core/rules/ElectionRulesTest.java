package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Голоси й вага скрині (TECH_SPEC 6.12, Б9, Б11). */
class ElectionRulesTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    @Test
    void oldVotersSplitEvenlyAndEveryCharterAddsAVoteForYavir() {
        assertEquals(new ElectionRules.Votes(30, 30), ElectionRules.count(0));
        assertEquals(new ElectionRules.Votes(70, 30), ElectionRules.count(40));
    }

    @Test
    void hundredVotersChestWeights() {
        assertEquals(100, ElectionRules.voters(40));
        assertEquals(65, ElectionRules.realChestWeight(40));
        assertEquals(80, ElectionRules.fakeChestWeight(40));
    }

    @Test
    void refusedBranchHasThirtyNineCharters() {
        assertEquals(99, ElectionRules.voters(39));
        assertEquals(65, ElectionRules.realChestWeight(39));
        assertEquals(80, ElectionRules.fakeChestWeight(39));
    }
}
