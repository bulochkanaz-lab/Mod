package ua.vilnahramota.server.content;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.vilnahramota.core.content.ContentSet;
import ua.vilnahramota.core.content.Condition;
import ua.vilnahramota.core.content.Dialogue;
import ua.vilnahramota.core.content.Effect;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.state.Scale;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Критерій М2: приклади з розділу 4 TECH_SPEC завантажуються, а зламаний файл зупиняє збірку.
 * Приклади лежать дослівно в fixtures/spec_examples, а NPC, якорі й тексти, на які вони посилаються, у fixtures/spec_support.
 */
class SpecExamplesTest {
    private static final Path FIXTURES = Path.of(System.getProperty("vilnahramota.fixtures", "src/test/resources/fixtures"));
    private static final Path EXAMPLES = FIXTURES.resolve("spec_examples/story");
    private static final Path SUPPORT = FIXTURES.resolve("spec_support");

    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    /** Файли з тек плюс справжній balance.json мода. */
    private static ContentFiles.Read read(Path... directories) {
        return ContentFiles.read(directories).with("balance", TestBalance.json());
    }

    @Test
    void everyExampleFromSectionFourLoads() {
        ContentFiles.Read read = read(EXAMPLES);
        ContentLoader.Result result = ContentLoader.read(read.files());

        assertEquals(List.of(), read.problems());
        assertEquals(List.of(), result.problems());
        ContentSet content = result.content();
        assertEquals(Set.of("walk1.donkey"), content.dialogues().keySet());
        assertEquals(Set.of("walk1.roof"), content.quests().keySet());
        assertEquals(Set.of("c1.knights"), content.scenes().keySet());
        assertEquals(Set.of("meadow.wake", "bridge.scale", "dungeon.cell_2"), content.anchors());
        assertTrue(content.balance().isPresent());
    }

    @Test
    void dialogueExampleMeansWhatItSays() {
        Dialogue dialogue = ContentLoader.read(read(EXAMPLES).files()).content().dialogues().get("walk1.donkey");

        assertEquals("a1", dialogue.start());
        assertEquals(Optional.of("podatok"), dialogue.nodes().get("a1").lookAt());
        List<Dialogue.Choice> choices = dialogue.nodes().get("c1").choices();
        assertEquals(3, choices.size());
        assertEquals(List.of(new Effect.AddScale(Scale.TRUST_ZLATA, 2), new Effect.SetFlag("zlata.knows_kremin", true)),
                choices.get(0).effects());
        assertEquals(List.of(), choices.get(2).effects());
        assertTrue(dialogue.nodes().get("a5").end());
    }

    @Test
    void questExampleMeansWhatItSays() {
        Quest quest = ContentLoader.read(read(EXAMPLES).files()).content().quests().get("walk1.roof");

        assertEquals(2, quest.chapter());
        assertEquals(Quest.ObjectiveType.TALK, quest.objectives().get(0).type());
        Quest.Objective slabs = quest.objectives().get(1);
        assertEquals(Quest.ObjectiveType.BLUEPRINT, slabs.type());
        assertEquals(Optional.of("dokiia_roof"), slabs.blueprint());
        assertEquals(Optional.of(6), slabs.count());
        assertEquals(List.of("talk"), slabs.after());
        assertEquals(120, quest.hintAfterSeconds());
        assertTrue(quest.canDecline());
        assertEquals(new Effect.ApplyPatch("dokiia_roof_fixed"), quest.onComplete().get(3));
    }

    @Test
    void sceneExampleMeansWhatItSays() {
        Scene scene = ContentLoader.read(read(EXAMPLES).files()).content().scenes().get("c1.knights");

        assertEquals(11, scene.steps().size());
        assertEquals(new Scene.Sound("vilna_hramota:hunting_horn", Scene.PLAYER, 1f), scene.steps().get(0).action());
        assertEquals(new Scene.Walk("orest", Scene.PLAYER, 4, Optional.of(60), Optional.of("knocked_out"), Optional.empty()),
                scene.steps().get(2).action());
        assertTrue(scene.steps().get(3).safePoint());
        assertTrue(scene.steps().get(4).action() instanceof Scene.Branch);
        Scene.Branch branch = (Scene.Branch) scene.steps().get(4).action();
        assertEquals(new Condition.Flag("c1.surrendered"), branch.condition());
        assertEquals(Optional.of("knocked_out"), branch.otherwise());
        assertEquals(Optional.of("ride"), scene.steps().get(5).label());
        assertEquals(new Scene.Fade(Scene.FadeTo.BLACK, 2), scene.steps().get(7).action());
    }

    @Test
    void examplesAloneReferToThingsThatAreNotThere() {
        List<String> problems = ContentFiles.check(read(EXAMPLES), Path.of("missing-uk_ua.json"), Path.of("missing-sounds.json"));

        assertHas(problems, "speaker: невідомий NPC «zlata»");
        assertHas(problems, "ключа «dlg.walk1.a1» немає в lang/uk_ua.json");
        assertHas(problems, "невідомий діалог «c1.knights»");
        assertHas(problems, "start_scene: невідома сцена «c1.ride»");
        assertHas(problems, "невідомий якір «dungeon.cell_1»");
        assertHas(problems, "невідомий звук «vilna_hramota:hunting_horn»");
        assertHas(problems, "прапорець «c1.surrendered» читається, але ніде не ставиться");
    }

    @Test
    void examplesWithTheirNpcsAnchorsAndTextsPassCheckContent() {
        List<String> problems = ContentFiles.check(read(EXAMPLES, SUPPORT.resolve("story")),
                SUPPORT.resolve("uk_ua.json"), SUPPORT.resolve("sounds.json"));

        assertEquals(List.of(), problems);
    }

    @Test
    void brokenFilesAreReportedWithTheirNames(@TempDir Path story) throws IOException {
        Files.createDirectories(story.resolve("dialogues"));
        Files.createDirectories(story.resolve("quests"));
        Files.writeString(story.resolve("dialogues/broken.json"), "{ \"id\": \"broken\", ", StandardCharsets.UTF_8);
        Files.writeString(story.resolve("dialogues/typo.json"), """
                { "id": "typo", "start": "a", "nodes": { "a": { "text": "x", "nxt": "b" } } }
                """, StandardCharsets.UTF_8);
        Files.writeString(story.resolve("quests/Bad Name.json"), "{}", StandardCharsets.UTF_8);

        List<String> problems = ContentFiles.check(read(story), Path.of("missing-uk_ua.json"), Path.of("missing-sounds.json"));

        assertHas(problems, "story/dialogues/broken.json: не вдалося прочитати JSON");
        assertHas(problems, "story/dialogues/typo.json: ");
        assertHas(problems, "[nxt]");
        assertHas(problems, "story/quests/Bad Name.json: недопустима назва файлу");
    }

    @Test
    void npcFileNameIsTheNpcName() {
        ContentFiles.Read read = read(EXAMPLES).with("npcs/zlata", JsonParser.parseString("{}"));

        assertTrue(ContentLoader.read(read.files()).content().npcs().contains("zlata"));
    }

    private static void assertHas(List<String> problems, String part) {
        assertTrue(problems.stream().anyMatch(problem -> problem.contains(part)),
                () -> "Немає проблеми з «" + part + "» серед:\n  " + String.join("\n  ", problems));
    }
}
