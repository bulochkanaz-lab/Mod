package ua.vilnahramota.core.event;

import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.CaseFile;
import ua.vilnahramota.core.state.Costume;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.core.state.Treasurer;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Події, через які StoryService змінює стан. */
class StoryEventTest {
    /** Стартовий стан читає balance.json, тому баланс ставимо раніше за це поле. */
    private static final StoryState START = start();

    private static StoryState start() {
        TestBalance.install();
        return StoryState.initial();
    }

    @Test
    void scaleEventsStayWithinBounds() {
        assertEquals(100, new StoryEvent.SetScale(Scale.TRUST_ZLATA, 150).applyTo(START).scales().trustZlata());
        assertEquals(0, new StoryEvent.SetScale(Scale.RESPECT_CITY, -3).applyTo(START).scales().respectCity());
        assertEquals(35, new StoryEvent.AddScale(Scale.TRUST_ZLATA, 15).applyTo(START).scales().trustZlata());
        assertEquals(0, new StoryEvent.AddScale(Scale.TRUST_ZLATA, -40).applyTo(START).scales().trustZlata());
    }

    @Test
    void flagsCanBeSetAndCleared() {
        StoryState set = new StoryEvent.SetFlag("c1.surrendered", true).applyTo(START);
        StoryState cleared = new StoryEvent.SetFlag("c1.surrendered", false).applyTo(set);

        assertTrue(set.hasFlag("c1.surrendered"));
        assertFalse(cleared.hasFlag("c1.surrendered"));
        assertThrows(IllegalArgumentException.class, () -> new StoryEvent.SetFlag(" ", true));
    }

    @Test
    void coinsNeverGoNegative() {
        assertEquals(10, new StoryEvent.AddCoins(10).applyTo(START).purse().coins());
        assertEquals(0, new StoryEvent.AddCoins(-10).applyTo(START).purse().coins());
        assertEquals(0, new StoryEvent.SetCoins(-5).applyTo(START).purse().coins());
        assertEquals(100, new StoryEvent.SetCoins(100).applyTo(START).purse().coins());
    }

    @Test
    void alleyChoiceIsStored() {
        assertEquals(Alley.HELPED, new StoryEvent.ChooseAlley(Alley.HELPED).applyTo(START).caseFile().alley());
        assertEquals(Alley.REFUSED, new StoryEvent.ChooseAlley(Alley.REFUSED).applyTo(START).caseFile().alley());
    }

    @Test
    void charterMakesHeroFree() {
        StoryState state = new StoryEvent.GrantCharter().applyTo(START);

        assertTrue(state.housing().charter());
        assertTrue(state.housing().free());
    }

    @Test
    void movingIntoFamilyStartsHannaPatienceFromVerdict() {
        StoryState acquitted = START.withCaseFile(new CaseFile(Alley.HELPED, Set.of(), 6, Costume.OWN, 0, 3, Treasurer.FLED));

        StoryState inFamily = new StoryEvent.SetAddress(Address.FAMILY).applyTo(acquitted);
        StoryState inMonastery = new StoryEvent.SetAddress(Address.MONASTERY).applyTo(inFamily);

        assertEquals(80, inFamily.scales().patienceHanna());
        assertEquals(Scales.NO_PATIENCE, inMonastery.scales().patienceHanna());
    }

    @Test
    void addressResetsMorningsWithout() {
        StoryState homeless = START.withHousing(START.housing().withAddress(Address.NONE, 2));

        assertEquals(0, new StoryEvent.SetAddress(Address.MONASTERY).applyTo(homeless).housing().daysWithout());
        StoryState sameAgain = new StoryEvent.SetAddress(Address.NONE).applyTo(homeless);
        assertSame(homeless, sameAgain);
    }

    @Test
    void workshopStagesAddBaronAnger() {
        StoryState state = START;
        for (int i = 0; i < 4; i++) {
            state = new StoryEvent.AdvanceWorkshop().applyTo(state);
        }

        assertEquals(3, state.workshop().stage());
        assertEquals(90, state.scales().angerBaron());
    }

    @Test
    void goToSetsNodeAndChapter() {
        StoryState trial = new StoryEvent.GoTo("c3.trial").applyTo(START);
        StoryState ending = new StoryEvent.GoTo("end.free_charter").applyTo(trial);

        assertEquals("c3.trial", trial.progress().node());
        assertEquals(3, trial.progress().chapter());
        assertEquals("end.free_charter", ending.progress().node());
        assertEquals(3, ending.progress().chapter());
        assertThrows(IllegalArgumentException.class, () -> new StoryEvent.GoTo("c9.nowhere"));
    }

    @Test
    void resetReturnsTheStartState() {
        StoryState changed = new StoryEvent.SetCoins(500).applyTo(new StoryEvent.GrantCharter().applyTo(START));

        assertEquals(StoryState.initial(), new StoryEvent.Reset().applyTo(changed));
    }
}
