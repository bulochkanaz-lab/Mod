package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.StoryState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Розділ 1 (TECH_SPEC 3.4, Б1, Б3): коли приходять лицарі, переходи вузлів, ім'я, дедлайн. */
class ChapterOneRulesTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    @Test
    void knightsComeAfterTheSecondNightFortyMinutesOrAtAPost() {
        long fortyMinutes = 40 * 60 * 20;
        assertFalse(ChapterOneRules.knightsDue(1, 0, false));
        assertFalse(ChapterOneRules.knightsDue(2, fortyMinutes - 1, false));
        assertTrue(ChapterOneRules.knightsDue(3, 0, false), "dawn of the third day");
        assertTrue(ChapterOneRules.knightsDue(1, fortyMinutes, false), "Б3: forty minutes without a bed");
        assertTrue(ChapterOneRules.knightsDue(1, 0, true), "Б1: the patrol at a post");
    }

    @Test
    void chapterOneNumbers() {
        assertEquals(5 * 60 * 20, ChapterOneRules.sleepHintTicks());
        assertEquals(12, ChapterOneRules.postRadius());
        assertEquals(1, ChapterOneRules.bootItems());
        assertEquals(18, ChapterOneRules.executionDay(3), "15 days from day 3 is the Day of Scales (3.5)");
    }

    @Test
    void advanceMovesOnlyFromTheExpectedNode() {
        StoryState start = StoryState.initial();

        StoryState knights = new StoryEvent.Advance(ChapterOneRules.SURVIVE, ChapterOneRules.KNIGHTS).applyTo(start);
        assertEquals(ChapterOneRules.KNIGHTS, knights.progress().node());
        assertEquals(1, knights.progress().chapter());

        assertSame(knights, new StoryEvent.Advance(ChapterOneRules.SURVIVE, ChapterOneRules.KNIGHTS).applyTo(knights),
                "a second transition from the old node changes nothing");

        StoryState work = new StoryEvent.Advance(ChapterOneRules.AUCTION, ChapterOneRules.WORK)
                .applyTo(new StoryEvent.GoTo(ChapterOneRules.AUCTION).applyTo(start));
        assertEquals(ChapterOneRules.WORK, work.progress().node());
        assertEquals(2, work.progress().chapter(), "the count's yard is chapter 2");

        assertThrows(IllegalArgumentException.class, () -> new StoryEvent.Advance("c1.nowhere", ChapterOneRules.WORK));
    }

    @Test
    void nameDeadlineAndCounter() {
        StoryState state = StoryState.initial();

        assertEquals("Максим", new StoryEvent.SetHeroName("Максим").applyTo(state).progress().heroName());
        assertEquals(18, new StoryEvent.SetDeadline(ChapterOneRules.DAY_OF_SCALES, 18).applyTo(state)
                .clock().deadlines().get(ChapterOneRules.DAY_OF_SCALES));
        assertEquals(1234, new StoryEvent.SetCounter(ChapterOneRules.SURVIVE_START, 1234).applyTo(state)
                .counters().get(ChapterOneRules.SURVIVE_START));
        assertThrows(IllegalArgumentException.class, () -> new StoryEvent.SetHeroName(" "));
    }
}
