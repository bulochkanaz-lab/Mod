package ua.vilnahramota.core.content;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Хід розмови (М5): репліки, вибір, приховані варіанти, порядок ефектів. Приклад — розмова через осла з TECH_SPEC 4.2. */
class DialogueSessionTest {
    private static Dialogue donkey;
    private static Condition.Context start;

    @BeforeAll
    static void load() throws IOException {
        TestBalance.install();
        Path fixtures = Path.of(System.getProperty("vilnahramota.fixtures", "src/test/resources/fixtures"));
        donkey = Json.parse(Dialogue.CODEC, Files.readString(
                fixtures.resolve("spec_examples/story/dialogues/walk1.donkey.json"), StandardCharsets.UTF_8));
        start = context(StoryState.initial());
    }

    private static Condition.Context context(StoryState state) {
        return new Condition.Context() {
            @Override
            public StoryState state() {
                return state;
            }

            @Override
            public int itemCount(String item) {
                return 0;
            }
        };
    }

    @Test
    void donkeyConversationPlaysToTheEnd() {
        DialogueSession session = new DialogueSession(donkey);
        assertEquals("a1", session.nodeId());
        assertEquals(List.of(), session.start());

        for (String expected : List.of("a2", "a3", "a4", "c1")) {
            DialogueSession.Step step = session.next();
            assertTrue(step.accepted());
            assertFalse(step.closed());
            assertEquals(expected, session.nodeId());
        }
        assertEquals(List.of(0, 1, 2), session.visibleChoices(start));

        DialogueSession.Step hay = session.choose(0, start);
        assertTrue(hay.accepted());
        assertEquals(List.of(new Effect.AddScale(Scale.TRUST_ZLATA, 2), new Effect.SetFlag("zlata.knows_kremin", true)),
                hay.effects());
        assertEquals("a5", session.nodeId());

        DialogueSession.Step end = session.next();
        assertTrue(end.accepted());
        assertTrue(end.closed());
        assertTrue(session.closed());
    }

    @Test
    void silenceIsAnAnswerWithoutEffects() {
        DialogueSession session = new DialogueSession(donkey);
        for (int i = 0; i < 4; i++) {
            session.next();
        }

        DialogueSession.Step silent = session.choose(2, start);

        assertTrue(silent.accepted());
        assertEquals(List.of(), silent.effects());
        assertEquals("a5", session.nodeId());
    }

    @Test
    void spaceDoesNotChooseAndAChoiceDoesNotSkipALine() {
        DialogueSession session = new DialogueSession(donkey);

        assertFalse(session.choose(0, start).accepted());
        assertEquals("a1", session.nodeId());
        for (int i = 0; i < 4; i++) {
            session.next();
        }
        assertFalse(session.next().accepted());
        assertFalse(session.choose(3, start).accepted());
        assertFalse(session.choose(-1, start).accepted());
        assertEquals("c1", session.nodeId());
    }

    @Test
    void hiddenChoiceIsNotShownAndCannotBeChosen() {
        Dialogue dialogue = Json.parse(Dialogue.CODEC, """
                { "id": "t", "start": "c", "nodes": {
                  "c": { "choices": [
                    { "text": "ok.always", "end": true },
                    { "text": "ok.secret", "end": true, "if": { "type": "flag", "flag": "knows" } }
                  ] } } }
                """);
        StoryState knows = new StoryEvent.SetFlag("knows", true).applyTo(StoryState.initial());

        assertEquals(List.of(0), new DialogueSession(dialogue).visibleChoices(start));
        assertEquals(List.of(0, 1), new DialogueSession(dialogue).visibleChoices(context(knows)));
        assertFalse(new DialogueSession(dialogue).choose(1, start).accepted());
        assertTrue(new DialogueSession(dialogue).choose(1, context(knows)).closed());
    }

    @Test
    void choiceEffectsComeBeforeTheEffectsOfTheNextNode() {
        Dialogue dialogue = Json.parse(Dialogue.CODEC, """
                { "id": "t", "start": "a", "nodes": {
                  "a": { "text": "ok.a", "effects": [ { "type": "record_fact", "fact": "first" } ], "next": "c" },
                  "c": { "choices": [
                    { "text": "ok.yes", "next": "b", "effects": [ { "type": "add_coins", "value": 5 } ] },
                    { "text": "ok.no", "end": true, "effects": [ { "type": "add_debt", "value": 5 } ] }
                  ] },
                  "b": { "text": "ok.b", "end": true, "effects": [ { "type": "set_flag", "flag": "paid" } ] }
                } }
                """);
        DialogueSession session = new DialogueSession(dialogue);

        assertEquals(List.of(new Effect.RecordFact("first")), session.start());
        session.next();
        assertEquals(List.of(new Effect.AddCoins(5), new Effect.SetFlag("paid", true)), session.choose(0, start).effects());

        DialogueSession refused = new DialogueSession(dialogue);
        refused.next();
        DialogueSession.Step no = refused.choose(1, start);
        assertTrue(no.closed());
        assertEquals(List.of(new Effect.AddDebt(5)), no.effects());
    }

    @Test
    void closedConversationAcceptsNothing() {
        Dialogue dialogue = Json.parse(Dialogue.CODEC, """
                { "id": "t", "start": "a", "nodes": { "a": { "text": "ok.a", "end": true } } }
                """);
        DialogueSession session = new DialogueSession(dialogue);

        assertTrue(session.next().closed());
        assertFalse(session.next().accepted());
        assertFalse(session.choose(0, start).accepted());
    }

    @Test
    void majorChoiceIsReadFromJson() {
        Dialogue dialogue = Json.parse(Dialogue.CODEC, """
                { "id": "t", "start": "c", "nodes": { "c": { "major": true, "choices": [ { "text": "ok.yes", "end": true } ] } } }
                """);

        assertTrue(dialogue.nodes().get("c").major());
        assertFalse(donkey.nodes().get("c1").major());
    }
}
