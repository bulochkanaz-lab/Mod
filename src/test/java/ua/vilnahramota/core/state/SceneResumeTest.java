package ua.vilnahramota.core.state;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.event.StoryEvent;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SceneResumeTest {
    @BeforeAll
    static void setup() {
        TestBalance.install();
    }

    @Test
    void schemaOneKeepsItsSafePoint() throws Exception {
        try (var input = getClass().getResourceAsStream("/fixtures/scene-v1.json")) {
            var old = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            var state = StoryState.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
            assertEquals(2, state.schema());
            assertEquals("c1.knights", state.progress().scene());
            assertEquals(3, state.progress().sceneStep());
            assertEquals(SceneResume.EMPTY, state.progress().resume());
            assertTrue(state.hasFlag("c1.surrendered"));
            assertEquals(24, state.purse().coins());
        }
    }

    @Test
    void futureVersionIsNotSilentlyOverwritten() {
        var future = JsonParser.parseString("{\"schema\":999}");
        assertTrue(StoryState.CODEC.parse(JsonOps.INSTANCE, future).error().isPresent());
    }

    @Test
    void savedRouteAndActorsSurviveAndClearOnNewScene() {
        var pose = new SceneResume.Pose(1.25, 2, -3.5, 179, -12);
        var saved = new SceneResume(Map.of("zlata", pose), Map.of("zlata", "podatok"),
                "count.walk1_camera", true, List.of(), "").advance(4).advance(7).inDialogue("a5");
        var state = new StoryEvent.SaveScene("walk1.donkey", 3, saved).applyTo(StoryState.initial());
        var json = StoryState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow();
        var loaded = StoryState.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(state, loaded);
        assertEquals(saved, loaded.progress().resume());
        assertEquals(SceneResume.EMPTY, new StoryEvent.StartScene("c1.ride").applyTo(loaded).progress().resume());
    }
}
