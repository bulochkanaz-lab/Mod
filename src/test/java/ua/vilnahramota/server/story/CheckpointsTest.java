package ua.vilnahramota.server.story;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Clock;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.StoryState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Точки повернення (TECH_SPEC 3.6) на рівні файлів: копія світу, опис, заміна й повернення. */
class CheckpointsTest {
    @TempDir
    Path world;

    private static StoryState day8;

    @BeforeAll
    static void state() {
        TestBalance.install();
        day8 = new StoryEvent.GoTo("c2.walk1").applyTo(StoryState.initial())
                .withClock(new Clock(8, Phase.MORNING, Map.of()));
    }

    @Test
    void aPointCopiesTheWorldWithoutPointsAndLock() throws IOException {
        makeWorld();

        Checkpoints.Info info = Checkpoints.write(world, null, Checkpoints.Kind.SLEEP, day8, 1000);
        Path sleep = Checkpoints.dir(world).resolve("sleep");

        assertEquals("level", read(sleep.resolve("level.dat")));
        assertEquals("roof", read(sleep.resolve("region/r.0.0.mca")));
        assertEquals("story", read(sleep.resolve("data/vilna_hramota_story.dat")));
        assertTrue(Files.isRegularFile(sleep.resolve("vilna_hramota/story")), "the story marker is part of the world");
        assertFalse(Files.exists(sleep.resolve("session.lock")));
        assertFalse(Files.exists(sleep.resolve("vilna_hramota/checkpoints")), "points are not copied into points");
        assertFalse(Files.exists(Checkpoints.dir(world).resolve("sleep.tmp")));
        assertEquals(new Checkpoints.Info(Checkpoints.Kind.SLEEP, 8, Phase.MORNING, 2, "c2.walk1", 1000,
                "level".length() + "roof".length() + "story".length()), info);
        assertEquals(List.of(info), Checkpoints.list(world));
    }

    @Test
    void returningRestoresBlocksItemsAndStory() throws IOException {
        makeWorld();
        Checkpoints.write(world, null, Checkpoints.Kind.SLEEP, day8, 1000);

        write(world.resolve("region/r.0.0.mca"), "broken roof");
        write(world.resolve("data/vilna_hramota_story.dat"), "later story");
        write(world.resolve("playerdata/hero.dat"), "new items");
        Files.delete(world.resolve("vilna_hramota/story"));

        Checkpoints.restore(world, Checkpoints.Kind.SLEEP);

        assertEquals("roof", read(world.resolve("region/r.0.0.mca")));
        assertEquals("story", read(world.resolve("data/vilna_hramota_story.dat")));
        assertFalse(Files.exists(world.resolve("playerdata/hero.dat")), "files made after the point are gone");
        assertTrue(Files.isRegularFile(world.resolve("vilna_hramota/story")));
        assertEquals("lock", read(world.resolve("session.lock")), "the lock stays where it was");
        assertFalse(Files.exists(world.resolve(Checkpoints.INFO_FILE)), "the description stays in the point");
        assertEquals(1, Checkpoints.list(world).size(), "the point can be used again");
        try (var entries = Files.list(Checkpoints.dir(world))) {
            assertEquals(List.of("sleep"), entries.map(path -> path.getFileName().toString()).toList());
        }
    }

    @Test
    void aNewPointReplacesTheOldOneOfTheSameKind() throws IOException {
        makeWorld();
        Checkpoints.write(world, null, Checkpoints.Kind.SLEEP, day8, 1000);
        write(world.resolve("region/r.0.0.mca"), "fixed roof");
        StoryState day9 = day8.withClock(new Clock(9, Phase.MORNING, Map.of()));

        Checkpoints.Info sleep = Checkpoints.write(world, null, Checkpoints.Kind.SLEEP, day9, 2000);
        Checkpoints.Info safe = Checkpoints.write(world, Checkpoints.dir(world).resolve("sleep"), Checkpoints.Kind.SAFE, day9, 2000);

        assertEquals("fixed roof", read(Checkpoints.dir(world).resolve("sleep/region/r.0.0.mca")));
        assertEquals("fixed roof", read(Checkpoints.dir(world).resolve("safe/region/r.0.0.mca")));
        assertEquals(sleep.bytes(), safe.bytes(), "the description is not counted in the size");
        assertEquals(List.of(Checkpoints.Kind.SLEEP, Checkpoints.Kind.SAFE),
                Checkpoints.list(world).stream().map(Checkpoints.Info::kind).toList());
        assertEquals(9, Checkpoints.list(world).getFirst().day());
    }

    @Test
    void unfinishedOrMissingPointsAreNotUsed() throws IOException {
        makeWorld();
        Files.createDirectories(Checkpoints.dir(world).resolve("sleep.tmp"));
        write(Checkpoints.dir(world).resolve("sleep.tmp/level.dat"), "half");

        assertEquals(List.of(), Checkpoints.list(world));
        assertThrows(IOException.class, () -> Checkpoints.restore(world, Checkpoints.Kind.SLEEP));
        assertEquals("level", read(world.resolve("level.dat")), "a failed return leaves the world as it was");
    }

    @Test
    void aPointCanBeDeleted() throws IOException {
        makeWorld();
        Checkpoints.write(world, null, Checkpoints.Kind.CHAPTER, day8, 1000);

        Checkpoints.delete(world, Checkpoints.Kind.CHAPTER);

        assertEquals(List.of(), Checkpoints.list(world));
        assertEquals("level", read(world.resolve("level.dat")));
    }

    @Test
    void kindsHaveStableFolderNames() {
        assertEquals(List.of("sleep", "safe", "chapter", "fork_recipe", "fork_election", "fork_king"),
                java.util.Arrays.stream(Checkpoints.Kind.values()).map(kind -> kind.id).toList());
        assertEquals(Checkpoints.Kind.SAFE, Checkpoints.Kind.byId("safe").orElseThrow());
        assertTrue(Checkpoints.Kind.byId("nope").isEmpty());
    }

    /** Маленький світ: рівень, регіон, стан історії, позначка історії й замок сесії. */
    private void makeWorld() throws IOException {
        write(world.resolve("level.dat"), "level");
        write(world.resolve("region/r.0.0.mca"), "roof");
        write(world.resolve("data/vilna_hramota_story.dat"), "story");
        write(world.resolve("vilna_hramota/story"), "");
        write(world.resolve("session.lock"), "lock");
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
