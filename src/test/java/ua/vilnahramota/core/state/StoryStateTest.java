package ua.vilnahramota.core.state;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoryStateTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    /** Приклад збереження з TECH_SPEC 3.3: вечір 16-го дня, розслідування. */
    private static final String EXAMPLE_3_3 = """
            {
              "schema": 1,
              "progress": { "node": "c3.case", "chapter": 3, "scene": "", "scene_step": 0, "ending": "", "hero_name": "Максим",
                "quests": { "case.seal": { "status": "active", "stage": 1, "done": { "lid": 1, "letter": 0 } } } },
              "clock": { "day": 16, "phase": "EVENING", "deadlines": { "day_of_scales": 18 } },
              "scales": { "trust_zlata": 67, "respect_city": 30, "patience_hanna": -1, "anger_baron": 0 },
              "purse": { "coins": 24, "debt": 0 },
              "housing": { "address": "BARRACKS", "free": false, "charter": false, "days_without": 0, "fines": 0, "joke_used": false },
              "case_file": { "alley": "HELPED", "evidence": ["TICKET", "CALCITE"], "slots_used": 3, "costume": "OWN",
                "mistakes": 0, "score": 0, "treasurer": "FREE" },
              "trade": { "sold_today": {}, "price_day": -1 },
              "workshop": { "stage": 0, "paper": 0, "books": 0, "workers": [], "ever_hired": [], "building": "NONE", "recipe_sold": false },
              "election": { "charters": [], "seized": [], "carrots_given": 4, "donkey_on_ballot": false, "chest": "IDLE",
                "chase_attempts": 0, "wish": "NONE" },
              "npcs": { "tymish": { "life": "JAILED", "named": true, "anchor": "", "memory": [] } },
              "flags": ["c1.surrendered", "walk3.both_sides", "count.two_conditions"],
              "counters": { "good_deeds": 4 },
              "facts": [ { "id": "neighbour_15_days", "day": 3 }, { "id": "new_gold_coin", "day": 14 } ],
              "patches": ["dokiia_roof_fixed", "well_fixed"]
            }
            """;

    @Test
    void initialStateMatchesScenario() {
        StoryState state = StoryState.initial();

        assertEquals(StoryState.SCHEMA, state.schema());
        assertEquals("c1.survive", state.progress().node());
        assertEquals(1, state.progress().chapter());
        assertEquals(1, state.clock().day());
        assertEquals(Phase.MORNING, state.clock().phase());

        assertEquals(20, state.scales().trustZlata());
        assertEquals(0, state.scales().respectCity());
        assertEquals(Scales.NO_PATIENCE, state.scales().patienceHanna());
        assertEquals(0, state.scales().angerBaron());

        assertEquals(0, state.purse().coins());
        assertEquals(0, state.purse().debt());
        assertEquals(Address.NONE, state.housing().address());
        assertFalse(state.housing().free());
        assertFalse(state.housing().charter());
        assertEquals(Alley.UNDECIDED, state.caseFile().alley());
        assertEquals(0, state.workshop().stage());
        assertEquals(Chest.IDLE, state.election().chest());
        assertEquals(Wish.NONE, state.election().wish());
        assertTrue(state.flags().isEmpty());
    }

    @Test
    void decodesTechSpecExample() {
        StoryState state = decode(JsonParser.parseString(EXAMPLE_3_3));

        assertEquals("c3.case", state.progress().node());
        assertEquals(3, state.progress().chapter());
        assertEquals("Максим", state.progress().heroName());
        assertEquals(new QuestState("active", 1, Map.of("lid", 1, "letter", 0)), state.progress().quests().get("case.seal"));
        assertEquals(new Clock(16, Phase.EVENING, Map.of("day_of_scales", 18)), state.clock());
        assertEquals(new Scales(67, 30, Scales.NO_PATIENCE, 0), state.scales());
        assertEquals(new Purse(24, 0), state.purse());
        assertEquals(Address.BARRACKS, state.housing().address());
        assertEquals(Alley.HELPED, state.caseFile().alley());
        assertEquals(Set.of(Evidence.TICKET, Evidence.CALCITE), state.caseFile().evidence());
        assertEquals(Costume.OWN, state.caseFile().costume());
        assertEquals(3, state.caseFile().slotsUsed());
        assertEquals(4, state.election().carrotsGiven());
        assertEquals(new NpcState(Life.JAILED, true, "", Set.of()), state.npcs().get("tymish"));
        assertEquals(Set.of("c1.surrendered", "walk3.both_sides", "count.two_conditions"), state.flags());
        assertEquals(Map.of("good_deeds", 4), state.counters());
        assertEquals(List.of(new Fact("neighbour_15_days", 3), new Fact("new_gold_coin", 14)), state.facts());
        assertEquals(Set.of("dokiia_roof_fixed", "well_fixed"), state.patches());
    }

    @Test
    void jsonRoundTripKeepsEverything() {
        StoryState example = decode(JsonParser.parseString(EXAMPLE_3_3));
        JsonElement encoded = StoryState.CODEC.encodeStart(JsonOps.INSTANCE, example).getOrThrow();

        assertEquals(example, decode(encoded));
        assertEquals(StoryState.initial(), decode(StoryState.CODEC.encodeStart(JsonOps.INSTANCE, StoryState.initial()).getOrThrow()));
    }

    @Test
    void encodedStateUsesTechSpecFieldNames() {
        JsonElement encoded = StoryState.CODEC.encodeStart(JsonOps.INSTANCE, StoryState.initial()).getOrThrow();

        assertEquals(-1, encoded.getAsJsonObject().getAsJsonObject("scales").get("patience_hanna").getAsInt());
        assertEquals("NONE", encoded.getAsJsonObject().getAsJsonObject("housing").get("address").getAsString());
        assertTrue(encoded.getAsJsonObject().has("case_file"));
    }

    @Test
    void missingFieldsTakeStartValues() {
        assertEquals(StoryState.initial(), decode(JsonParser.parseString("{}")));
        assertEquals(20, decode(JsonParser.parseString("{ \"scales\": { \"respect_city\": 5 } }")).scales().trustZlata());
    }

    @Test
    void unknownValueIsAnErrorNotASilentDefault() {
        DataResult<StoryState> result = StoryState.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{ \"housing\": { \"address\": \"CASTLE\" } }"));

        assertTrue(result.error().isPresent());
    }

    @Test
    void collectionsAreImmutable() {
        StoryState state = decode(JsonParser.parseString(EXAMPLE_3_3));

        assertThrows(UnsupportedOperationException.class, () -> state.flags().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> state.counters().put("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> state.caseFile().evidence().add(Evidence.SEAL));
    }

    @Test
    void chapterComesFromNodeName() {
        assertEquals(3, Progress.chapterOf("c3.case"));
        assertEquals(6, Progress.chapterOf("c6.king"));
        assertEquals(-1, Progress.chapterOf("end.free_charter"));
        assertTrue(Progress.isKnownNode("c2.walk4"));
        assertTrue(Progress.isKnownNode("end.free_charter"));
        assertFalse(Progress.isKnownNode("end."));
        assertFalse(Progress.isKnownNode("c7.secret"));
    }

    private static StoryState decode(JsonElement json) {
        return StoryState.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
    }
}
