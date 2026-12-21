package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.AddressRules.Outcome;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.CaseFile;
import ua.vilnahramota.core.state.Costume;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.core.state.Treasurer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AddressRulesTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    @Test
    void withAddressEveryMorningIsOk() {
        for (Address address : Address.values()) {
            if (address == Address.NONE) continue;
            for (int days = 0; days <= 5; days++) {
                assertEquals(Outcome.OK, AddressRules.morning(address, days));
            }
        }
    }

    @Test
    void withoutAddressWarningThenFineThenArrest() {
        assertEquals(Outcome.WARNING, AddressRules.morning(Address.NONE, 0));
        assertEquals(Outcome.WARNING, AddressRules.morning(Address.NONE, 1));
        assertEquals(Outcome.FINE, AddressRules.morning(Address.NONE, 2));
        assertEquals(Outcome.ARREST, AddressRules.morning(Address.NONE, 3));
        assertEquals(Outcome.ARREST, AddressRules.morning(Address.NONE, 10));
    }

    @Test
    void threeMorningsWithoutAddressInARow() {
        int days = 0;
        List<Outcome> outcomes = new ArrayList<>();
        for (int morning = 0; morning < 3; morning++) {
            days = AddressRules.daysWithoutAfterMorning(Address.NONE, days);
            outcomes.add(AddressRules.morning(Address.NONE, days));
        }

        assertEquals(List.of(Outcome.WARNING, Outcome.FINE, Outcome.ARREST), outcomes);
    }

    @Test
    void addressResetsTheCounter() {
        assertEquals(0, AddressRules.daysWithoutAfterMorning(Address.MONASTERY, 2));
        assertEquals(3, AddressRules.daysWithoutAfterMorning(Address.NONE, 2));
    }

    @Test
    void beforeCharterOnlyBarracks() {
        StoryState slave = StoryState.initial();

        assertTrue(AddressRules.canMoveTo(slave, Address.BARRACKS));
        assertTrue(AddressRules.canMoveTo(slave, Address.NONE));
        assertFalse(AddressRules.canMoveTo(slave, Address.FAMILY));
        assertFalse(AddressRules.canMoveTo(slave, Address.MONASTERY));
        assertFalse(AddressRules.canMoveTo(slave, Address.OWN_HOUSE));
    }

    @Test
    void familyOnlyWhenHeroHelpedInTheAlley() {
        StoryState helped = withCharter(Alley.HELPED);
        StoryState refused = withCharter(Alley.REFUSED);

        assertTrue(AddressRules.canMoveTo(helped, Address.FAMILY));
        assertFalse(AddressRules.canMoveTo(refused, Address.FAMILY));
        assertFalse(AddressRules.canMoveTo(helped, Address.BARRACKS));
    }

    @Test
    void familyDoesNotTakeTheHeroBack() {
        StoryState inFamily = new StoryEvent.SetAddress(Address.FAMILY).applyTo(withCharter(Alley.HELPED));
        StoryState movedOut = new StoryEvent.SetAddress(Address.MONASTERY).applyTo(inFamily);
        StoryState evicted = new StoryEvent.SetAddress(Address.NONE).applyTo(inFamily);

        assertFalse(inFamily.hasFlag(AddressRules.FAMILY_LEFT_FLAG));
        assertFalse(AddressRules.canMoveTo(movedOut, Address.FAMILY));
        assertFalse(AddressRules.canMoveTo(evicted, Address.FAMILY));
        assertTrue(AddressRules.canMoveTo(evicted, Address.MONASTERY));
    }

    @Test
    void charterStartsTheAddressLawFromTheBarracks() {
        StoryState slave = new StoryEvent.SetAddress(Address.BARRACKS).applyTo(StoryState.initial());
        StoryState free = new StoryEvent.GrantCharter().applyTo(slave);

        assertEquals(Address.BARRACKS, slave.housing().address());
        assertEquals(Address.NONE, free.housing().address());
        int firstMorning = AddressRules.daysWithoutAfterMorning(free.housing().address(), free.housing().daysWithout());
        assertEquals(Outcome.WARNING, AddressRules.morning(free.housing().address(), firstMorning));
    }

    @Test
    void monasteryAlwaysAcceptsAFreeCitizen() {
        assertTrue(AddressRules.canMoveTo(withCharter(Alley.HELPED), Address.MONASTERY));
        assertTrue(AddressRules.canMoveTo(withCharter(Alley.REFUSED), Address.MONASTERY));
    }

    @Test
    void ownHouseNeedsThePurchase() {
        StoryState free = withCharter(Alley.REFUSED);
        StoryState owner = new StoryEvent.SetFlag(AddressRules.HOUSE_BOUGHT_FLAG, true).applyTo(free);

        assertFalse(AddressRules.canMoveTo(free, Address.OWN_HOUSE));
        assertTrue(AddressRules.canMoveTo(owner, Address.OWN_HOUSE));
    }

    @Test
    void familyStartPatienceFollowsVerdict() {
        assertEquals(100, AddressRules.familyStartPatience(caseFile(4)));
        assertEquals(80, AddressRules.familyStartPatience(caseFile(3)));
        assertEquals(60, AddressRules.familyStartPatience(caseFile(2)));
        assertEquals(40, AddressRules.familyStartPatience(caseFile(1)));
        assertEquals(40, AddressRules.familyStartPatience(caseFile(0)));
    }

    private static StoryState withCharter(Alley alley) {
        StoryState state = new StoryEvent.ChooseAlley(alley).applyTo(StoryState.initial());
        return new StoryEvent.GrantCharter().applyTo(state);
    }

    private static CaseFile caseFile(int score) {
        return new CaseFile(Alley.HELPED, Set.of(), 0, Costume.NONE, 0, score, Treasurer.FREE);
    }
}
