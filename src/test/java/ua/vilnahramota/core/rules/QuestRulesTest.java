package ua.vilnahramota.core.rules;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.state.QuestState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Завдання з TECH_SPEC 4.3: доступні цілі, мета на HUD, прогрес, завершення, відмова. Приклад — «Дах баби Докії». */
class QuestRulesTest {
    private static Quest roof;

    @BeforeAll
    static void load() throws IOException {
        Path fixtures = Path.of(System.getProperty("vilnahramota.fixtures", "src/test/resources/fixtures"));
        String json = Files.readString(fixtures.resolve("spec_examples/story/quests/walk1.roof.json"), StandardCharsets.UTF_8);
        roof = Quest.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static List<String> available(QuestState state) {
        return QuestRules.available(roof, state).stream().map(Quest.Objective::id).toList();
    }

    @Test
    void roofStartsWithTalkingToDokiia() {
        assertEquals(List.of("talk"), available(QuestState.STARTED));
        assertEquals("talk", QuestRules.goal(roof, QuestState.STARTED).orElseThrow().id());
    }

    @Test
    void slabsWaitForTheTalk() {
        assertSame(QuestState.STARTED, QuestRules.advance(roof, QuestState.STARTED, "slabs", 1));

        QuestState talked = QuestRules.advance(roof, QuestState.STARTED, "talk", 1);
        assertEquals(List.of("slabs"), available(talked));
        assertEquals(1, talked.stage());
    }

    @Test
    void sixSlabsFinishTheRoof() {
        QuestState state = QuestRules.advance(roof, QuestState.STARTED, "talk", 1);
        for (int slab = 1; slab <= 5; slab++) {
            state = QuestRules.advance(roof, state, "slabs", 1);
            assertEquals(slab, QuestRules.progress(state, roof.objectives().get(1)));
            assertFalse(QuestRules.complete(roof, state));
        }
        state = QuestRules.advance(roof, state, "slabs", 1);

        assertTrue(QuestRules.complete(roof, state));
        assertEquals(2, state.stage());
        assertEquals(Map.of("talk", 1, "slabs", 6), state.done());
        assertTrue(QuestRules.goal(roof, state).isEmpty());
        assertEquals(QuestState.DONE, QuestRules.finish(state).status());
    }

    @Test
    void progressNeverGoesPastTheCount() {
        QuestState state = QuestRules.advance(roof, QuestState.STARTED, "talk", 5);
        state = QuestRules.advance(roof, state, "slabs", 100);

        assertEquals(Map.of("talk", 1, "slabs", 6), state.done());
    }

    @Test
    void collectedAmountFollowsTheInventoryUntilDone() {
        QuestState state = QuestRules.advance(roof, QuestState.STARTED, "talk", 1);
        state = QuestRules.setProgress(roof, state, "slabs", 4);
        assertEquals(4, QuestRules.progress(state, roof.objectives().get(1)));
        state = QuestRules.setProgress(roof, state, "slabs", 2);
        assertEquals(2, QuestRules.progress(state, roof.objectives().get(1)));

        QuestState done = QuestRules.setProgress(roof, state, "slabs", 6);
        assertSame(done, QuestRules.setProgress(roof, done, "slabs", 0));
    }

    @Test
    void declineOnlyWhenAllowedAndActive() {
        QuestState declined = QuestRules.decline(roof, QuestState.STARTED);
        assertEquals(QuestState.DECLINED, declined.status());
        assertTrue(QuestRules.available(roof, declined).isEmpty());
        assertSame(declined, QuestRules.advance(roof, declined, "talk", 1));

        Quest strict = new Quest(roof.id(), roof.title(), roof.chapter(), roof.objectives(), roof.hintAfterSeconds(),
                false, roof.onComplete());
        assertSame(QuestState.STARTED, QuestRules.decline(strict, QuestState.STARTED));
    }

    @Test
    void finishedQuestHasNoGoal() {
        QuestState done = new QuestState(QuestState.DONE, 2, Map.of("talk", 1, "slabs", 6));

        assertFalse(QuestRules.active(done));
        assertTrue(QuestRules.goal(roof, done).isEmpty());
        assertFalse(QuestRules.active(null));
    }
}
