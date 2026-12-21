package ua.vilnahramota.core.rules;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.ContentSet;
import ua.vilnahramota.core.content.Effect;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.CaseFile;
import ua.vilnahramota.core.state.Clock;
import ua.vilnahramota.core.state.Costume;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.Purse;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.core.state.Trade;
import ua.vilnahramota.core.state.Treasurer;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Календар (TECH_SPEC 3.5): небо за фазою, ранок і прогноз перед сном, дії на пів дня. */
class CalendarRulesTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    // ---- Небо ----

    @Test
    void skyWalksToTheEndOfThePhaseAndWaits() {
        Clock morning = new Clock(3, Phase.MORNING, Map.of());
        long dawn = 2 * CalendarRules.DAY_TICKS;

        assertEquals(dawn + 1, CalendarRules.nextSky(morning, dawn));
        assertEquals(dawn + 6000, CalendarRules.nextSky(morning, dawn + 6000), "noon: the morning waits");
        assertEquals(dawn, CalendarRules.nextSky(morning, 10), "an old sky jumps to the story day");
        assertEquals(dawn + 6000, CalendarRules.nextSky(morning, dawn + 15000), "a later sky comes back to noon");

        Clock night = new Clock(3, Phase.NIGHT, Map.of());
        assertEquals(dawn + 12000, CalendarRules.nextSky(night, dawn + 3000), "waiting jumps to sunset");
        assertEquals(dawn + 18000, CalendarRules.nextSky(night, dawn + 18000), "the night waits at midnight");
        assertEquals(dawn, CalendarRules.dawn(3));
    }

    @Test
    void chapterOneFollowsTheWorldSky() {
        assertFalse(CalendarRules.storyTime(1));
        assertTrue(CalendarRules.storyTime(2));
        assertEquals(Phase.MORNING, CalendarRules.skyPhase(0));
        assertEquals(Phase.MORNING, CalendarRules.skyPhase(5999));
        assertEquals(Phase.EVENING, CalendarRules.skyPhase(6000));
        assertEquals(Phase.NIGHT, CalendarRules.skyPhase(12000));
        assertEquals(Phase.NIGHT, CalendarRules.skyPhase(23999));
        assertEquals(Phase.MORNING, CalendarRules.skyPhase(24000));
        assertEquals(0, CalendarRules.skyDay(23999));
        assertEquals(1, CalendarRules.skyDay(24000));
    }

    @Test
    void onlyTheNightNeedsSleep() {
        assertTrue(CalendarRules.canWait(Phase.MORNING));
        assertTrue(CalendarRules.canWait(Phase.EVENING));
        assertFalse(CalendarRules.canWait(Phase.NIGHT));
    }

    // ---- Ранок ----

    @Test
    void nightBringsTheNextMorning() {
        StoryState evening = StoryState.initial()
                .withClock(new Clock(7, Phase.EVENING, Map.of()))
                .withTrade(new Trade(Map.of("iron", 2), -1));

        CalendarRules.Morning morning = CalendarRules.nextMorning(evening);

        assertEquals(new Clock(8, Phase.MORNING, Map.of()), morning.state().clock());
        assertEquals(Map.of(), morning.state().trade().soldToday(), "two batches a day start again");
        assertEquals(List.of(new CalendarRules.Line("vg.forecast.day", List.of("8"), false)), morning.lines());
        assertFalse(morning.danger());
        assertEquals(morning.state(), new StoryEvent.NewDay().applyTo(evening), "the event is the forecast");
    }

    @Test
    void hannaLosesPatienceEveryMorning() {
        StoryState family = inFamily(3);
        assertEquals(80, family.scales().patienceHanna());

        CalendarRules.Morning morning = CalendarRules.nextMorning(family);

        assertEquals(72, morning.state().scales().patienceHanna());
        assertTrue(morning.lines().contains(new CalendarRules.Line("vg.forecast.hanna", List.of("8"), false)));
        assertFalse(morning.danger());
    }

    @Test
    void evictionIsADangerAndTheFirstMorningWithoutAnAddress() {
        StoryState family = inFamily(3);
        family = family.withScales(family.scales().with(ua.vilnahramota.core.state.Scale.PATIENCE_HANNA, 8))
                .withPurse(new Purse(50, 0));

        CalendarRules.Morning morning = CalendarRules.nextMorning(family);
        StoryState after = morning.state();

        assertTrue(morning.danger());
        assertEquals(Address.NONE, after.housing().address());
        assertEquals(Scales.NO_PATIENCE, after.scales().patienceHanna());
        assertTrue(after.hasFlag(AddressRules.FAMILY_LEFT_FLAG), "the family does not take the hero back");
        assertEquals(1, after.housing().daysWithout());
        assertEquals(List.of("vg.forecast.day", "vg.forecast.evicted", "vg.forecast.address.warning", "vg.forecast.tax"),
                keys(morning), "no family fee after the eviction");
        assertEquals(new Purse(45, 0), after.purse());
    }

    @Test
    void threeMorningsWithoutAnAddressEndInArrest() {
        StoryState free = new StoryEvent.GrantCharter().applyTo(StoryState.initial()).withPurse(new Purse(30, 0));

        CalendarRules.Morning first = CalendarRules.nextMorning(free);
        assertEquals(List.of("vg.forecast.day", "vg.forecast.address.warning", "vg.forecast.tax"), keys(first));
        assertEquals(new Purse(25, 0), first.state().purse());

        CalendarRules.Morning second = CalendarRules.nextMorning(first.state());
        assertEquals(List.of("vg.forecast.day", "vg.forecast.address.fine", "vg.forecast.tax"), keys(second));
        assertEquals(new Purse(0, 0), second.state().purse(), "fine 20 and tax 5");
        assertEquals(1, second.state().housing().fines());
        assertFalse(second.danger());

        CalendarRules.Morning third = CalendarRules.nextMorning(second.state());
        assertTrue(third.danger());
        assertTrue(third.lines().contains(new CalendarRules.Line("vg.forecast.address.arrest", List.of(), true)));
        assertTrue(third.state().hasFlag(AddressRules.ARRESTED_FLAG));
        assertEquals(new Purse(0, 0), third.state().purse(), "no tax on the morning of the arrest");
    }

    @Test
    void anAddressKeepsTheLawQuiet() {
        StoryState monastery = new StoryEvent.SetAddress(Address.MONASTERY)
                .applyTo(new StoryEvent.GrantCharter().applyTo(StoryState.initial()))
                .withPurse(new Purse(10, 0));

        CalendarRules.Morning morning = CalendarRules.nextMorning(monastery);

        assertEquals(List.of("vg.forecast.day", "vg.forecast.tax"), keys(morning));
        assertEquals(0, morning.state().housing().daysWithout());
        assertEquals(new Purse(5, 0), morning.state().purse());
    }

    @Test
    void whatTheCoinsDoNotCoverGoesIntoDebt() {
        StoryState family = inFamily(4).withPurse(new Purse(3, 4));

        CalendarRules.Morning morning = CalendarRules.nextMorning(family);

        assertEquals(new Purse(0, 11), morning.state().purse(), "tax 5 and family fee 5 with 3 coins");
        assertTrue(morning.lines().contains(new CalendarRules.Line("vg.forecast.family_fee", List.of("5"), false)));
        assertTrue(morning.lines().contains(new CalendarRules.Line("vg.forecast.debt", List.of("7"), false)));
    }

    @Test
    void aSlaveHasNoAddressLawAndNoTax() {
        StoryState slave = new StoryEvent.SetAddress(Address.BARRACKS).applyTo(StoryState.initial());

        CalendarRules.Morning morning = CalendarRules.nextMorning(slave.withPurse(new Purse(10, 0)));

        assertEquals(List.of("vg.forecast.day"), keys(morning));
        assertEquals(new Purse(10, 0), morning.state().purse());
    }

    @Test
    void deadlinesCountDown() {
        StoryState state = StoryState.initial()
                .withClock(new Clock(16, Phase.NIGHT, Map.of("day_of_scales", 18, "trial", 21, "past", 3)));

        CalendarRules.Morning day17 = CalendarRules.nextMorning(state);
        assertEquals(List.of(
                new CalendarRules.Line("vg.forecast.day", List.of("17"), false),
                new CalendarRules.Line("vg.forecast.deadline.one", List.of("vg.deadline.day_of_scales", "1"), false),
                new CalendarRules.Line("vg.forecast.deadline.few", List.of("vg.deadline.trial", "4"), false)),
                day17.lines());

        CalendarRules.Morning day18 = CalendarRules.nextMorning(day17.state());
        assertTrue(day18.lines().contains(new CalendarRules.Line("vg.forecast.deadline.today", List.of("vg.deadline.day_of_scales"), false)));
    }

    @Test
    void chapterFivePricesFallDayByDay() {
        StoryState chapter5 = new StoryEvent.GoTo("c5.letters").applyTo(StoryState.initial());
        assertEquals(-1, chapter5.trade().priceDay());

        StoryState first = CalendarRules.nextMorning(chapter5).state();
        StoryState second = CalendarRules.nextMorning(first).state();

        assertEquals(0, first.trade().priceDay());
        assertEquals(1, second.trade().priceDay());
        assertEquals(-1, CalendarRules.nextMorning(StoryState.initial()).state().trade().priceDay(), "before chapter 5");
    }

    @Test
    void ukrainianNumberForms() {
        assertEquals("one", CalendarRules.pluralForm(1));
        assertEquals("few", CalendarRules.pluralForm(2));
        assertEquals("few", CalendarRules.pluralForm(4));
        assertEquals("many", CalendarRules.pluralForm(5));
        assertEquals("many", CalendarRules.pluralForm(11));
        assertEquals("many", CalendarRules.pluralForm(14));
        assertEquals("one", CalendarRules.pluralForm(21));
        assertEquals("few", CalendarRules.pluralForm(23));
        assertEquals("many", CalendarRules.pluralForm(111));
    }

    @Test
    void everyForecastKeyIsTranslated() throws IOException {
        JsonObject lang;
        try (Reader reader = Files.newBufferedReader(
                TestBalance.resources().resolve("assets/vilna_hramota/lang/uk_ua.json"), StandardCharsets.UTF_8)) {
            lang = JsonParser.parseReader(reader).getAsJsonObject();
        }
        for (String key : CalendarRules.KEYS) {
            assertTrue(lang.has(key), key);
        }
    }

    // ---- Пів дня ----

    @Test
    void halfDayActionsAreKnownBeforehand() {
        Quest work = parse(Quest.CODEC, """
                { "id": "work", "title": "test.work", "chapter": 2, "hint_after_seconds": 120, "can_decline": false,
                  "objectives": [ { "id": "w", "type": "wait", "text": "test.work.w" } ],
                  "on_complete": [ { "type": "end_phase" } ] }""");
        Quest walk = parse(Quest.CODEC, """
                { "id": "walk", "title": "test.walk", "chapter": 2, "hint_after_seconds": 120, "can_decline": true,
                  "objectives": [ { "id": "w", "type": "wait", "text": "test.walk.w" } ] }""");
        Scene shift = parse(Scene.CODEC, """
                { "id": "shift", "steps": [ { "do": "effects", "effects": [ { "type": "end_phase" } ] } ] }""");
        ContentSet content = new ContentSet(Map.of(), Map.of("work", work, "walk", walk), Map.of("shift", shift),
                Set.of(), Set.of(), Optional.empty());

        assertTrue(CalendarRules.halfDay(List.of(new Effect.EndPhase()), content));
        assertTrue(CalendarRules.halfDay(List.of(new Effect.StartQuest("work")), content));
        assertTrue(CalendarRules.halfDay(List.of(new Effect.StartScene("shift")), content));
        assertFalse(CalendarRules.halfDay(List.of(new Effect.StartQuest("walk"), new Effect.AddCoins(2)), content));
        assertFalse(CalendarRules.halfDay(List.of(new Effect.StartQuest("missing")), content));
    }

    // ---- Допоміжне ----

    /** Вільний герой у родині Тимоша з вироком на score очок. */
    private static StoryState inFamily(int score) {
        StoryState state = new StoryEvent.GrantCharter().applyTo(StoryState.initial())
                .withCaseFile(new CaseFile(Alley.HELPED, Set.of(), 6, Costume.OWN, 0, score, Treasurer.FLED));
        return new StoryEvent.SetAddress(Address.FAMILY).applyTo(state);
    }

    private static List<String> keys(CalendarRules.Morning morning) {
        return morning.lines().stream().map(CalendarRules.Line::key).toList();
    }

    private static <T> T parse(Codec<T> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }
}
