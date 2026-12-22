package ua.vilnahramota.server.content;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.content.TestBalance;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Чотири ноти Тимоша (TECH_SPEC 8): ля, до, мі, ре. Висота, тривалість і колір нот такі, як у таблиці. */
class MelodyTest {
    private static final List<Float> PITCHES = List.of(1.1892f, 1.4142f, 1.7818f, 1.5874f);

    @Test
    void theNeighbourWhistlesFourNotes() throws IOException {
        var file = TestBalance.resources().resolve("data/vilna_hramota/story/scenes/c1.dungeon.json");
        Scene scene = Scene.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file))).getOrThrow();
        var notes = scene.steps().stream().map(Scene.Step::action)
                .filter(Scene.Sound.class::isInstance).map(Scene.Sound.class::cast).toList();
        var ticks = scene.steps().stream().map(Scene.Step::action)
                .filter(Scene.Wait.class::isInstance).map(Scene.Wait.class::cast)
                .map(wait -> Math.round(wait.seconds() * 20)).toList();

        assertEquals(PITCHES, notes.stream().map(Scene.Sound::pitch).toList());
        assertEquals(List.of(6, 6, 6, 12), ticks);
        notes.forEach(note -> {
            assertEquals("minecraft:block.note_block.flute", note.sound());
            assertEquals("tymish", note.at(), "the notes fly up over the neighbour's head");
        });
    }

    @Test
    void noteBlockNumbersMatchTheTable() {
        assertEquals(List.of(15, 18, 22, 20), PITCHES.stream().map(Scene.Sound::note).toList());
        assertEquals(12, Scene.Sound.note(1));
        assertEquals(0, Scene.Sound.note(0));
        assertEquals(24, Scene.Sound.note(4));
    }
}
