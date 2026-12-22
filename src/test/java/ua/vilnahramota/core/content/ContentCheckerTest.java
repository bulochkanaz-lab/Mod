package ua.vilnahramota.core.content;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Перевірки TECH_SPEC 4.5 і 9.4: кожна помилка моделі чи автора має бути видно до запуску гри. */
class ContentCheckerTest {
    /** Предмети, сутності, звуки й ключі перекладу, які «існують» у цих тестах. */
    private static final ContentChecker.Known KNOWN = new ContentChecker.Known(
            Set.of("minecraft:bread")::contains,
            Set.of("minecraft:silverfish")::contains,
            Set.of("minecraft:block.note_block.flute")::contains,
            key -> key.startsWith("ok."));

    private static final String DIALOGUE = """
            { "id": "d", "start": "a", "nodes": {
              "a": { "speaker": "zlata", "text": "ok.a", "next": "c" },
              "c": { "choices": [
                { "text": "ok.yes", "next": "b", "effects": [ { "type": "set_flag", "flag": "x" } ] },
                { "text": "ok.no", "end": true,
                  "if": { "type": "has_item", "item": "minecraft:bread" } }
              ] },
              "b": { "speaker": "hordii", "text": "ok.b", "end": true }
            } }
            """;

    private static final String QUEST = """
            { "id": "q", "title": "ok.title", "chapter": 2,
              "objectives": [
                { "id": "talk", "type": "talk", "npc": "zlata", "text": "ok.talk" },
                { "id": "bring", "type": "deliver", "item": "minecraft:bread", "npc": "zlata", "count": 16,
                  "text": "ok.bring", "after": ["talk"] }
              ],
              "hint_after_seconds": 120, "can_decline": true,
              "on_complete": [ { "type": "add_scale", "scale": "trust_zlata", "value": 5 } ] }
            """;

    private static final String SCENE = """
            { "id": "s", "steps": [
              { "do": "spawn", "npc": "zlata", "near": "player" },
              { "do": "dialogue", "id": "d" },
              { "do": "branch", "if": { "type": "flag", "flag": "x" }, "then": "yes" },
              { "do": "say", "npc": "zlata", "text": "ok.no" },
              { "do": "stop" },
              { "label": "yes", "do": "teleport", "target": "player", "anchor": "market.dokiia" },
              { "do": "effects", "effects": [ { "type": "give_item", "item": "minecraft:bread" },
                                              { "type": "start_quest", "quest": "q" } ] }
            ] }
            """;

    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    /** Правильний контент, до якого кожен тест додає одну помилку. */
    private static final class Content {
        private final Map<String, Dialogue> dialogues = new HashMap<>();
        private final Map<String, Quest> quests = new HashMap<>();
        private final Map<String, Scene> scenes = new HashMap<>();
        private Optional<Balance> balance = Optional.of(TestBalance.load());

        Content() {
            dialogue(DIALOGUE).quest(QUEST).scene(SCENE);
        }

        Content dialogue(String json) {
            Dialogue dialogue = Json.parse(Dialogue.CODEC, json);
            dialogues.put(dialogue.id(), dialogue);
            return this;
        }

        Content quest(String json) {
            Quest quest = Json.parse(Quest.CODEC, json);
            quests.put(quest.id(), quest);
            return this;
        }

        Content scene(String json) {
            Scene scene = Json.parse(Scene.CODEC, json);
            scenes.put(scene.id(), scene);
            return this;
        }

        Content noBalance() {
            balance = Optional.empty();
            return this;
        }

        List<String> check() {
            ContentSet content = new ContentSet(dialogues, quests, scenes, Set.of("zlata", "hordii"),
                    Set.of("market.dokiia"), balance);
            return ContentChecker.check(content, KNOWN);
        }
    }

    private static void assertProblem(List<String> problems, String part) {
        assertTrue(problems.stream().anyMatch(problem -> problem.contains(part)),
                () -> "Немає проблеми з «" + part + "» серед:\n  " + String.join("\n  ", problems));
    }

    @Test
    void validContentHasNoProblems() {
        assertEquals(List.of(), new Content().check());
    }

    @Test
    void dialogueLeadsToAMissingNode() {
        List<String> problems = new Content().dialogue(DIALOGUE.replace("\"next\": \"b\"", "\"next\": \"bb\"")).check();

        assertProblem(problems, "діалог d, вузол c, варіант 1: next веде в невідомий вузол «bb»");
    }

    @Test
    void nodeWithoutAnExit() {
        List<String> problems = new Content().dialogue(DIALOGUE.replace("\"text\": \"ok.b\", \"end\": true", "\"text\": \"ok.b\"")).check();

        assertProblem(problems, "вузол b: немає виходу");
    }

    @Test
    void nodeThatNobodyReachesAndALoopWithoutEnd() {
        String dialogue = """
                { "id": "loop", "start": "a", "nodes": {
                  "a": { "text": "ok.a", "next": "b" },
                  "b": { "text": "ok.b", "next": "a" },
                  "lost": { "text": "ok.lost", "end": true }
                } }
                """;
        List<String> problems = new Content().dialogue(dialogue).check();

        assertProblem(problems, "діалог loop, вузол lost: недосяжний");
        assertProblem(problems, "діалог loop, вузол a: звідси розмова ніколи не закінчиться");
    }

    @Test
    void unknownNpcAnchorItemSceneAndQuest() {
        List<String> problems = new Content()
                .dialogue(DIALOGUE.replace("\"speaker\": \"hordii\"", "\"speaker\": \"hordiy\""))
                .scene(SCENE.replace("market.dokiia", "market.dokia")
                        .replace("{ \"type\": \"give_item\", \"item\": \"minecraft:bread\" }", "{ \"type\": \"give_item\", \"item\": \"minecraft:bred\" }")
                        .replace("\"quest\": \"q\"", "\"quest\": \"qq\""))
                .dialogue("""
                        { "id": "e", "start": "a", "nodes": { "a": { "text": "ok.a", "end": true,
                          "effects": [ { "type": "start_scene", "scene": "c1.ride" } ] } } }
                        """)
                .check();

        assertProblem(problems, "speaker: невідомий NPC «hordiy»");
        assertProblem(problems, "невідомий якір «market.dokia»");
        assertProblem(problems, "невідомий предмет «minecraft:bred»");
        assertProblem(problems, "start_quest: невідоме завдання «qq»");
        assertProblem(problems, "start_scene: невідома сцена «c1.ride»");
    }

    @Test
    void flagReadButNeverSet() {
        List<String> problems = new Content().scene(SCENE.replace("\"flag\": \"x\" }, \"then\"", "\"flag\": \"y\" }, \"then\"")).check();

        assertProblem(problems, "прапорець «y» читається, але ніде не ставиться");
    }

    @Test
    void clearingAFlagDoesNotCountAsSettingIt() {
        List<String> problems = new Content().dialogue(DIALOGUE.replace(
                "{ \"type\": \"set_flag\", \"flag\": \"x\" }", "{ \"type\": \"set_flag\", \"flag\": \"x\", \"value\": false }")).check();

        assertProblem(problems, "прапорець «x» читається, але ніде не ставиться");
    }

    @Test
    void missingTranslation() {
        List<String> problems = new Content().dialogue(DIALOGUE.replace("ok.yes", "dlg.yes")).check();

        assertProblem(problems, "ключа «dlg.yes» немає в lang/uk_ua.json");
    }

    @Test
    void scaleStepAboveFortyIsRejected() {
        assertEquals(List.of(), new Content().quest(QUEST.replace("\"value\": 5", "\"value\": -40")).check());
        List<String> problems = new Content().quest(QUEST.replace("\"value\": 5", "\"value\": 41")).check();

        assertProblem(problems, "add_scale trust_zlata на 41");
    }

    @Test
    void objectiveFieldsFollowItsType() {
        List<String> problems = new Content().quest(QUEST
                .replace("\"type\": \"talk\", \"npc\": \"zlata\"", "\"type\": \"talk\", \"item\": \"minecraft:bread\"")
                .replace("\"after\": [\"talk\"]", "\"after\": [\"bring\"]")).check();

        assertProblem(problems, "ціль talk: для типу talk потрібне поле npc");
        assertProblem(problems, "ціль talk: тип talk не має поля item");
        assertProblem(problems, "ціль bring: after посилається на саму ціль");
    }

    @Test
    void objectivesWaitingForEachOther() {
        String quest = QUEST.replace("\"type\": \"talk\", \"npc\": \"zlata\", \"text\": \"ok.talk\"",
                "\"type\": \"talk\", \"npc\": \"zlata\", \"text\": \"ok.talk\", \"after\": [\"bring\"]");
        List<String> problems = new Content().quest(quest).check();

        assertProblem(problems, "цілі чекають одна на одну через after: [talk, bring]");
    }

    @Test
    void sceneLabelsAndUnreachableSteps() {
        List<String> problems = new Content().scene("""
                { "id": "t", "steps": [
                  { "do": "branch", "if": { "type": "flag", "flag": "x" }, "then": "end", "else": "nowhere" },
                  { "do": "wait", "seconds": 1 },
                  { "label": "end", "do": "stop" }
                ] }
                """).check();

        assertProblem(problems, "сцена t, крок 1 (branch): else: невідома мітка «nowhere»");
        assertProblem(problems, "сцена t, крок 2 (wait): недосяжний");
    }

    @Test
    void onHitLeadsToALabelAndTheHeroRidesToAnAnchor() {
        List<String> problems = new Content().scene("""
                { "id": "t", "steps": [
                  { "do": "walk", "npc": "zlata", "to": "player", "on_hit": "nowhere" },
                  { "do": "walk", "npc": "zlata", "to": "player", "on_hit": "hit" },
                  { "do": "camera", "to": "market.dokiia", "ride": true },
                  { "do": "camera", "to": "zlata", "ride": true },
                  { "do": "stop" },
                  { "label": "hit", "do": "stop" }
                ] }
                """).check();

        assertProblem(problems, "сцена t, крок 1 (walk): on_hit: невідома мітка «nowhere»");
        assertProblem(problems, "сцена t, крок 4 (camera): ride: герой їде лише до якоря, а «zlata» не якір");
        assertEquals(2, problems.size(), () -> String.join("\n", problems)); // крок 6 досяжний через on_hit
    }

    @Test
    void sceneTargetIsPlayerNpcOrAnchor() {
        List<String> problems = new Content().scene(SCENE.replace("\"near\": \"player\"", "\"near\": \"hero\"")).check();

        assertProblem(problems, "near: «hero» не гравець, не NPC і не якір");
    }

    @Test
    void unknownSoundAndEntity() {
        List<String> problems = new Content()
                .scene("""
                        { "id": "t", "steps": [ { "do": "sound", "sound": "vilna_hramota:hunting_horn" } ] }
                        """)
                .quest("""
                        { "id": "rats", "title": "ok.rats", "chapter": 4, "hint_after_seconds": 120, "can_decline": false,
                          "objectives": [ { "id": "rats", "type": "defeat", "entity": "minecraft:rat", "count": 5, "text": "ok.rats" } ] }
                        """)
                .check();

        assertProblem(problems, "невідомий звук «vilna_hramota:hunting_horn»");
        assertProblem(problems, "невідомий тип сутності «minecraft:rat»");
    }

    @Test
    void majorFrameOnlyOnAChoiceAndAtMostFourChoices() {
        List<String> problems = new Content().dialogue("""
                { "id": "m", "start": "a", "nodes": {
                  "a": { "text": "ok.a", "major": true, "next": "c" },
                  "c": { "major": true, "choices": [
                    { "text": "ok.1", "end": true }, { "text": "ok.2", "end": true }, { "text": "ok.3", "end": true },
                    { "text": "ok.4", "end": true }, { "text": "ok.5", "end": true }
                  ] }
                } }
                """).check();

        assertProblem(problems, "діалог m, вузол a: major буває лише у вузлі з choices");
        assertProblem(problems, "діалог m, вузол c: 5 варіантів, а клавіш вибору лише 4");
        assertEquals(2, problems.size(), () -> String.join("\n", problems));
    }

    @Test
    void talkMayNameItsDialogueAndOnlyTalkOrDeliverMay() {
        assertEquals(List.of(), new Content().quest(QUEST.replace(
                "\"npc\": \"zlata\", \"text\": \"ok.talk\"", "\"npc\": \"zlata\", \"text\": \"ok.talk\", \"dialogue\": \"d\"")).check());

        List<String> problems = new Content()
                .quest(QUEST.replace("\"npc\": \"zlata\", \"text\": \"ok.talk\"",
                        "\"npc\": \"zlata\", \"text\": \"ok.talk\", \"dialogue\": \"nope\""))
                .quest("""
                        { "id": "walk", "title": "ok.walk", "chapter": 2, "hint_after_seconds": 120, "can_decline": true,
                          "objectives": [ { "id": "go", "type": "reach", "anchor": "market.dokiia", "dialogue": "d", "text": "ok.go" } ] }
                        """)
                .check();

        assertProblem(problems, "завдання q, ціль talk: dialogue: невідомий діалог «nope»");
        assertProblem(problems, "завдання walk, ціль go: тип reach не має поля dialogue");
    }

    @Test
    void chaseValidatesBackgroundRunAndFormation() {
        var valid = """
                { "id": "hunt", "steps": [
                    { "do": "walk", "npc": "zlata", "to": "player", "pass_by": 5, "timeout": 6 },
                    { "do": "walk", "npc": "hordii", "to": "player", "followers": ["zlata"] }
                ] }
                """;
        assertEquals(List.of(), new Content().scene(valid).check());
        assertProblem(new Content().scene(valid.replace("timeout", "stop_at")).check(), "pass_by");
        assertProblem(new Content().scene(valid.replace("[\"zlata\"]", "[\"hordii\"]")).check(), "двічі");
        assertProblem(new Content().scene(valid.replace("[\"zlata\"]", "[\"unknown\"]")).check(), "unknown");
    }

    @Test
    void missingBalanceIsAProblem() {
        assertProblem(new Content().noBalance().check(), "balance.json");
    }
}
