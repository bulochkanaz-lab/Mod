package ua.vilnahramota.core.content;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Evidence;
import ua.vilnahramota.core.state.Fact;
import ua.vilnahramota.core.state.Life;
import ua.vilnahramota.core.state.NpcState;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ефекти з TECH_SPEC 4.2: формат JSON і як кожен змінює стан. */
class EffectTest {
    private static StoryState start;

    @BeforeAll
    static void balance() {
        TestBalance.install();
        start = StoryState.initial();
    }

    /** Ефект із JSON, застосований до стану так, як це робить StoryService.applyEffects. */
    private static StoryState apply(String json, StoryState state) {
        Effect effect = Json.parse(Effect.CODEC, json);
        return effect.toEvent().orElseThrow().applyTo(state);
    }

    @Test
    void flagsScalesCoinsAndDebt() {
        StoryState state = apply("{ \"type\": \"set_flag\", \"flag\": \"zlata.knows_kremin\" }", start);
        assertTrue(state.hasFlag("zlata.knows_kremin"));
        assertFalse(apply("{ \"type\": \"set_flag\", \"flag\": \"zlata.knows_kremin\", \"value\": false }", state)
                .hasFlag("zlata.knows_kremin"));

        assertEquals(22, apply("{ \"type\": \"add_scale\", \"scale\": \"trust_zlata\", \"value\": 2 }", start).scales().trustZlata());
        assertEquals(0, apply("{ \"type\": \"add_scale\", \"scale\": \"trust_zlata\", \"value\": -40 }", start).scales().trustZlata());
        assertEquals(10, apply("{ \"type\": \"add_coins\", \"value\": 10 }", start).purse().coins());
        assertEquals(0, apply("{ \"type\": \"add_coins\", \"value\": -10 }", start).purse().coins());

        StoryState fined = apply("{ \"type\": \"add_debt\", \"value\": 20 }", start);
        assertEquals(20, fined.purse().debt());
        assertEquals(5, apply("{ \"type\": \"add_debt\", \"value\": -15 }", fined).purse().debt());
        assertEquals(0, apply("{ \"type\": \"add_debt\", \"value\": -50 }", fined).purse().debt());
    }

    @Test
    void evidenceAndCharter() {
        StoryState state = apply("{ \"type\": \"add_evidence\", \"evidence\": \"calcite\" }", start);
        assertEquals(Set.of(Evidence.CALCITE), state.caseFile().evidence());
        assertSame(state, apply("{ \"type\": \"add_evidence\", \"evidence\": \"calcite\" }", state));

        StoryState free = apply("{ \"type\": \"grant_charter\" }", start);
        assertTrue(free.housing().charter());
        assertTrue(free.housing().free());
    }

    @Test
    void questStartsOnceAndKeepsItsProgress() {
        StoryState started = apply("{ \"type\": \"start_quest\", \"quest\": \"walk1.roof\" }", start);
        assertEquals(QuestState.STARTED, started.progress().quests().get("walk1.roof"));

        Map<String, QuestState> inProgress = Map.of("walk1.roof", new QuestState(QuestState.ACTIVE, 1, Map.of("talk", 1)));
        StoryState later = started.withProgress(started.progress().withQuests(inProgress));
        assertSame(later, apply("{ \"type\": \"start_quest\", \"quest\": \"walk1.roof\" }", later));
    }

    @Test
    void sceneStartsFromItsFirstStep() {
        StoryState state = start.withProgress(start.progress().withScene("c1.knights", 7));
        StoryState next = apply("{ \"type\": \"start_scene\", \"scene\": \"c1.ride\" }", state);

        assertEquals("c1.ride", next.progress().scene());
        assertEquals(0, next.progress().sceneStep());
    }

    @Test
    void patchIsRecordedOnce() {
        StoryState fixed = apply("{ \"type\": \"apply_patch\", \"patch\": \"dokiia_roof_fixed\" }", start);

        assertEquals(Set.of("dokiia_roof_fixed"), fixed.patches());
        assertSame(fixed, apply("{ \"type\": \"apply_patch\", \"patch\": \"dokiia_roof_fixed\" }", fixed));
    }

    @Test
    void halfDayActionEndsThePhaseButNotTheNight() {
        StoryState evening = apply("{ \"type\": \"end_phase\" }", start);
        StoryState night = apply("{ \"type\": \"end_phase\" }", evening);

        assertEquals(Phase.EVENING, evening.clock().phase());
        assertEquals(Phase.NIGHT, night.clock().phase());
        assertSame(night, apply("{ \"type\": \"end_phase\" }", night));
        assertEquals(start.clock().day(), night.clock().day());
    }

    @Test
    void factKeepsTheDayItWasLearned() {
        StoryState known = apply("{ \"type\": \"record_fact\", \"fact\": \"neighbour_15_days\" }", start);

        assertEquals(List.of(new Fact("neighbour_15_days", 1)), known.facts());
        assertSame(known, apply("{ \"type\": \"record_fact\", \"fact\": \"neighbour_15_days\" }", known));
    }

    @Test
    void npcChangesOnlyTheGivenFields() {
        StoryState jailed = apply("{ \"type\": \"set_npc\", \"npc\": \"tymish\", \"life\": \"jailed\" }", start);
        StoryState named = apply("{ \"type\": \"set_npc\", \"npc\": \"tymish\", \"named\": true }", jailed);

        assertEquals(new NpcState(Life.JAILED, false, "", Set.of()), jailed.npc("tymish"));
        assertEquals(new NpcState(Life.JAILED, true, "", Set.of()), named.npc("tymish"));
        assertEquals(NpcState.INITIAL, named.npc("les"));
        Json.error(Effect.CODEC, "{ \"type\": \"set_npc\", \"npc\": \"tymish\" }");
    }

    @Test
    void worldEffectsHaveNoStoryEvent() {
        assertEquals(Optional.empty(), Json.parse(Effect.CODEC, "{ \"type\": \"give_item\", \"item\": \"minecraft:bread\", \"count\": 3 }").toEvent());
        assertEquals(Optional.empty(), Json.parse(Effect.CODEC, "{ \"type\": \"take_item\", \"item\": \"minecraft:bread\" }").toEvent());
        assertEquals(new Effect.PlaySound("minecraft:block.note_block.flute", 1f, 1.1892f),
                Json.parse(Effect.CODEC, "{ \"type\": \"play_sound\", \"sound\": \"minecraft:block.note_block.flute\", \"pitch\": 1.1892 }"));
    }

    @Test
    void patienceOutsideTheFamilyStaysOff() {
        StoryState state = apply("{ \"type\": \"add_scale\", \"scale\": \"patience_hanna\", \"value\": 3 }", start);

        assertEquals(Scales.NO_PATIENCE, state.scales().patienceHanna());
    }

    @Test
    void madeUpNamesAreErrors() {
        assertTrue(Json.error(Effect.CODEC, "{ \"type\": \"add_money\", \"value\": 1 }").contains("add_money"));
        assertTrue(Json.error(Effect.CODEC, "{ \"type\": \"add_coins\", \"amount\": 1 }").contains("[amount]"));
        assertTrue(Json.error(Effect.CODEC, "{ \"type\": \"grant_charter\", \"npc\": \"hanna\" }").contains("[npc]"));
        Json.error(Effect.CODEC, "{ \"type\": \"give_item\", \"item\": \"minecraft:bread\", \"count\": 0 }");
    }

    @Test
    void everyTypeSurvivesARoundTrip() {
        String[] all = {
                "{ \"type\": \"set_flag\", \"flag\": \"a\", \"value\": false }",
                "{ \"type\": \"add_scale\", \"scale\": \"anger_baron\", \"value\": 30 }",
                "{ \"type\": \"add_coins\", \"value\": -60 }",
                "{ \"type\": \"add_debt\", \"value\": 20 }",
                "{ \"type\": \"give_item\", \"item\": \"minecraft:bread\", \"count\": 16 }",
                "{ \"type\": \"take_item\", \"item\": \"minecraft:white_wool\", \"count\": 12 }",
                "{ \"type\": \"add_evidence\", \"evidence\": \"seal\" }",
                "{ \"type\": \"grant_charter\" }",
                "{ \"type\": \"start_quest\", \"quest\": \"walk1.roof\" }",
                "{ \"type\": \"start_scene\", \"scene\": \"c1.ride\" }",
                "{ \"type\": \"apply_patch\", \"patch\": \"well_fixed\" }",
                "{ \"type\": \"end_phase\" }",
                "{ \"type\": \"record_fact\", \"fact\": \"new_gold_coin\" }",
                "{ \"type\": \"set_npc\", \"npc\": \"tymish\", \"life\": \"active\", \"named\": true, \"anchor\": \"dungeon.cell_2\" }",
                "{ \"type\": \"play_sound\", \"sound\": \"vilna_hramota:hunting_horn\", \"volume\": 0.5 }"
        };
        assertEquals(15, all.length);
        for (String json : all) {
            Effect effect = Json.parse(Effect.CODEC, json);
            assertEquals(effect, Json.roundTrip(Effect.CODEC, effect), json);
        }
    }
}
