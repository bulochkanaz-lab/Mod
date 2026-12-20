package ua.vilnahramota.core.content;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Evidence;
import ua.vilnahramota.core.state.Life;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Умови з TECH_SPEC 4.2: формат JSON і що кожна перевіряє. */
class ConditionTest {
    private static StoryState start;

    @BeforeAll
    static void balance() {
        TestBalance.install();
        start = StoryState.initial();
    }

    private static boolean test(String json, StoryState state) {
        return test(json, state, Map.of());
    }

    private static boolean test(String json, StoryState state, Map<String, Integer> items) {
        Condition condition = Json.parse(Condition.CODEC, json);
        return condition.test(new Condition.Context() {
            @Override
            public StoryState state() {
                return state;
            }

            @Override
            public int itemCount(String item) {
                return items.getOrDefault(item, 0);
            }
        });
    }

    @Test
    void flagNotAllAny() {
        StoryState surrendered = new StoryEvent.SetFlag("c1.surrendered", true).applyTo(start);
        String flag = "{ \"type\": \"flag\", \"flag\": \"c1.surrendered\" }";

        assertFalse(test(flag, start));
        assertTrue(test(flag, surrendered));
        assertTrue(test("{ \"type\": \"not\", \"condition\": " + flag + " }", start));
        assertFalse(test("{ \"type\": \"all\", \"conditions\": [" + flag + ", { \"type\": \"day_min\", \"value\": 2 }] }", surrendered));
        assertTrue(test("{ \"type\": \"any\", \"conditions\": [" + flag + ", { \"type\": \"day_min\", \"value\": 1 }] }", start));
    }

    @Test
    void scaleLimitsAreInclusive() {
        StoryState trusted = new StoryEvent.SetScale(Scale.TRUST_ZLATA, 40).applyTo(start);

        assertTrue(test("{ \"type\": \"scale_min\", \"scale\": \"trust_zlata\", \"value\": 40 }", trusted));
        assertFalse(test("{ \"type\": \"scale_min\", \"scale\": \"trust_zlata\", \"value\": 41 }", trusted));
        assertTrue(test("{ \"type\": \"scale_max\", \"scale\": \"trust_zlata\", \"value\": 40 }", trusted));
        assertFalse(test("{ \"type\": \"scale_max\", \"scale\": \"trust_zlata\", \"value\": 39 }", trusted));
    }

    @Test
    void hannaPatienceOutsideTheFamilyMatchesNoLimit() {
        assertFalse(test("{ \"type\": \"scale_max\", \"scale\": \"patience_hanna\", \"value\": 25 }", start));
        assertFalse(test("{ \"type\": \"scale_min\", \"scale\": \"patience_hanna\", \"value\": 0 }", start));
    }

    @Test
    void coinsDayAndPhase() {
        StoryState rich = new StoryEvent.SetCoins(60).applyTo(start);
        StoryState evening = new StoryEvent.EndPhase().applyTo(start);

        assertTrue(test("{ \"type\": \"coins_min\", \"value\": 60 }", rich));
        assertFalse(test("{ \"type\": \"coins_min\", \"value\": 61 }", rich));
        assertTrue(test("{ \"type\": \"day_min\", \"value\": 1 }", start));
        assertFalse(test("{ \"type\": \"day_min\", \"value\": 2 }", start));
        assertTrue(test("{ \"type\": \"phase\", \"phase\": \"morning\" }", start));
        assertTrue(test("{ \"type\": \"phase\", \"phase\": \"evening\" }", evening));
    }

    @Test
    void hasItemCountsThePlayersItems() {
        String bread = "{ \"type\": \"has_item\", \"item\": \"minecraft:bread\", \"count\": 16 }";

        assertTrue(test(bread, start, Map.of("minecraft:bread", 16)));
        assertFalse(test(bread, start, Map.of("minecraft:bread", 15)));
        assertTrue(test("{ \"type\": \"has_item\", \"item\": \"minecraft:bread\" }", start, Map.of("minecraft:bread", 1)));
    }

    @Test
    void npcEvidenceAndAlley() {
        StoryState state = new StoryEvent.SetNpc("tymish", Optional.of(Life.JAILED), Optional.empty(), Optional.empty()).applyTo(start);
        state = new StoryEvent.AddEvidence(Evidence.TICKET).applyTo(state);
        state = new StoryEvent.ChooseAlley(Alley.HELPED).applyTo(state);

        assertTrue(test("{ \"type\": \"npc_is\", \"npc\": \"tymish\", \"life\": \"jailed\" }", state));
        assertTrue(test("{ \"type\": \"npc_is\", \"npc\": \"les\", \"life\": \"active\" }", state));
        assertTrue(test("{ \"type\": \"evidence\", \"evidence\": \"ticket\" }", state));
        assertFalse(test("{ \"type\": \"evidence\", \"evidence\": \"seal\" }", state));
        assertTrue(test("{ \"type\": \"alley\", \"alley\": \"helped\" }", state));
        assertFalse(test("{ \"type\": \"alley\", \"alley\": \"refused\" }", state));
    }

    @Test
    void madeUpNamesAreErrors() {
        assertTrue(Json.error(Condition.CODEC, "{ \"type\": \"flag_set\", \"flag\": \"x\" }").contains("flag_set"));
        assertTrue(Json.error(Condition.CODEC, "{ \"type\": \"flag\", \"flag\": \"x\", \"value\": true }").contains("[value]"));
        assertTrue(Json.error(Condition.CODEC, "{ \"type\": \"scale_min\", \"scale\": \"trust\", \"value\": 1 }").contains("trust"));
        assertTrue(Json.error(Condition.CODEC, "{ \"type\": \"alley\", \"alley\": \"HELPED\" }").contains("HELPED"));
        Json.error(Condition.CODEC, "{ \"type\": \"all\", \"conditions\": [] }");
        Json.error(Condition.CODEC, "{ \"type\": \"has_item\", \"item\": \"minecraft:bread\", \"count\": 0 }");
        Json.error(Condition.CODEC, "{ \"type\": \"flag\", \"flag\": \"two words\" }");
    }

    @Test
    void everyTypeSurvivesARoundTrip() {
        String[] all = {
                "{ \"type\": \"flag\", \"flag\": \"a\" }",
                "{ \"type\": \"not\", \"condition\": { \"type\": \"flag\", \"flag\": \"a\" } }",
                "{ \"type\": \"all\", \"conditions\": [{ \"type\": \"flag\", \"flag\": \"a\" }] }",
                "{ \"type\": \"any\", \"conditions\": [{ \"type\": \"flag\", \"flag\": \"a\" }] }",
                "{ \"type\": \"scale_min\", \"scale\": \"respect_city\", \"value\": 30 }",
                "{ \"type\": \"scale_max\", \"scale\": \"respect_city\", \"value\": 9 }",
                "{ \"type\": \"coins_min\", \"value\": 60 }",
                "{ \"type\": \"has_item\", \"item\": \"minecraft:white_wool\", \"count\": 12 }",
                "{ \"type\": \"phase\", \"phase\": \"night\" }",
                "{ \"type\": \"day_min\", \"value\": 15 }",
                "{ \"type\": \"npc_is\", \"npc\": \"tymish\", \"life\": \"dead\" }",
                "{ \"type\": \"evidence\", \"evidence\": \"witness\" }",
                "{ \"type\": \"alley\", \"alley\": \"undecided\" }"
        };
        assertEquals(13, all.length);
        for (String json : all) {
            Condition condition = Json.parse(Condition.CODEC, json);
            assertEquals(condition, Json.roundTrip(Condition.CODEC, condition), json);
        }
    }
}
