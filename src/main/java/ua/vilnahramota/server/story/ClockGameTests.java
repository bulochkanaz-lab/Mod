package ua.vilnahramota.server.story;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.AddressRules;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.server.world.ZoneService;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Календар у грі (TECH_SPEC 3.5, 3.6, М8): «Зачекати», сон із прогнозом, ніч під затемненням,
 * точки повернення після сну й світанки розділу 1. Кожен тест у своїй групі: вони змінюють спільний стан і небо.
 */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClockGameTests {
    private ClockGameTests() {
    }

    /** Ранок → «Зачекати» → вечір → сон → ранок наступного дня, точки sleep і chapter. */
    @GameTest(template = "test/empty", batch = "clock", timeoutTicks = 400)
    public static void waitSleepAndWakeUp(GameTestHelper test) {
        MinecraftServer server = test.getLevel().getServer();
        FakePlayer player = setup(test);
        BlockPos bed = bed(test, player);
        StoryService.apply(server, new StoryEvent.GoTo("c2.work"));
        Path world = Checkpoints.worldDir(server);

        test.startSequence()
                .thenExecuteAfter(2, () -> {
                    test.assertFalse(daylight(test.getLevel()), "story time stops the daylight cycle from chapter 2");
                    long sky = test.getLevel().getDayTime();
                    test.assertTrue(sky >= 0 && sky <= 6000, "a morning sky: " + sky);
                    test.assertTrue(StoryClock.waitPhase(player), "wait in the morning");
                    test.assertFalse(StoryClock.waitPhase(player), "no second wait during the fade");
                })
                .thenExecuteAfter(2 * StoryClock.WAIT_FADE + 2, () -> {
                    test.assertFalse(StoryClock.fading(player), "the screen is light again");
                    StoryState evening = StoryService.getState(server);
                    test.assertTrue(evening.clock().phase() == Phase.EVENING && evening.clock().day() == 1, "evening of day 1");
                    long sky = test.getLevel().getDayTime();
                    test.assertTrue(sky >= 6000 && sky <= 12000, "the sky jumped to noon: " + sky);
                    test.assertTrue(StoryClock.requestSleep(player, bed), "forecast");
                    test.assertTrue(StoryClock.sleep(player, false), "nothing dangerous to confirm");
                })
                .thenExecuteAfter(StoryClock.NIGHT_FADE + 2, () -> {
                    StoryState morning = StoryService.getState(server);
                    test.assertTrue(morning.clock().day() == 2 && morning.clock().phase() == Phase.MORNING, "morning of day 2");
                    long sky = test.getLevel().getDayTime();
                    test.assertTrue(sky >= CalendarRules.dawn(2) && sky <= CalendarRules.dawn(2) + 6000, "dawn of day 2: " + sky);
                    List<Checkpoints.Kind> kinds = Checkpoints.list(world).stream().map(Checkpoints.Info::kind).toList();
                    test.assertTrue(kinds.contains(Checkpoints.Kind.SLEEP) && kinds.contains(Checkpoints.Kind.CHAPTER),
                            "sleep and chapter points: " + kinds);
                    test.assertFalse(kinds.contains(Checkpoints.Kind.SAFE), "no safe point before chapter 4");
                    Checkpoints.Info sleep = Checkpoints.list(world).getFirst();
                    test.assertTrue(sleep.day() == 2 && sleep.chapter() == 2, "the point holds the new morning");
                    test.assertTrue(world.resolve("vilna_hramota/checkpoints/sleep/level.dat").toFile().isFile(), "a world copy");
                })
                .thenExecuteAfter(StoryClock.NIGHT_FADE + 2, () -> {
                    test.assertFalse(StoryClock.fading(player), "the fade is over");
                    cleanup(server, world);
                })
                .thenExecuteAfter(2, () -> test.assertTrue(daylight(test.getLevel()), "chapter 1 again: the world's own time"))
                .thenSucceed();
    }

    /** Виселення в прогнозі — небезпечний рядок: без підтвердження сну немає, з ним уранці герой без адреси. */
    @GameTest(template = "test/empty", batch = "clock_danger", timeoutTicks = 300)
    public static void dangerNeedsConfirmation(GameTestHelper test) {
        MinecraftServer server = test.getLevel().getServer();
        FakePlayer player = setup(test);
        BlockPos bed = bed(test, player);
        Path world = Checkpoints.worldDir(server);
        StoryService.apply(server, new StoryEvent.GoTo("c4.house"));
        StoryService.apply(server, new StoryEvent.GrantCharter());
        StoryService.apply(server, new StoryEvent.ChooseAlley(Alley.HELPED));
        test.assertTrue(StoryService.setAddress(server, Address.FAMILY), "the family takes the hero in");
        StoryService.setScale(server, Scale.PATIENCE_HANNA, 8);

        test.startSequence()
                .thenExecuteAfter(2, () -> {
                    test.assertTrue(CalendarRules.nextMorning(StoryService.getState(server)).danger(), "eviction is dangerous");
                    test.assertTrue(StoryClock.requestSleep(player, bed), "forecast");
                    test.assertFalse(StoryClock.sleep(player, false), "danger is not confirmed");
                    test.assertFalse(StoryClock.sleep(player, true), "the forecast was used up");
                    test.assertTrue(StoryClock.requestSleep(player, bed), "forecast again");
                    test.assertTrue(StoryClock.sleep(player, true), "danger confirmed");
                })
                .thenExecuteAfter(StoryClock.NIGHT_FADE + 2, () -> {
                    StoryState morning = StoryService.getState(server);
                    test.assertTrue(morning.housing().address() == Address.NONE, "evicted");
                    test.assertTrue(morning.hasFlag(AddressRules.FAMILY_LEFT_FLAG), "the family will not take the hero back");
                    test.assertTrue(morning.housing().daysWithout() == 1, "the first morning without an address");
                    List<Checkpoints.Kind> kinds = Checkpoints.list(world).stream().map(Checkpoints.Info::kind).toList();
                    test.assertFalse(kinds.contains(Checkpoints.Kind.SAFE), "no safe point without an address: " + kinds);
                })
                .thenExecuteAfter(StoryClock.NIGHT_FADE + 2, () -> cleanup(server, world))
                .thenSucceed();
    }

    /** Розділ 1: небо йде саме, кожен світанок — новий сюжетний день, фаза йде за небом. */
    @GameTest(template = "test/empty", batch = "clock_sky", timeoutTicks = 200)
    public static void chapterOneCountsDawns(GameTestHelper test) {
        MinecraftServer server = test.getLevel().getServer();
        ServerLevel level = test.getLevel();
        setup(test);
        Path world = Checkpoints.worldDir(server);
        level.setDayTime(5990);

        test.startSequence()
                .thenExecuteAfter(20, () -> {
                    test.assertTrue(daylight(level), "the world's own time in chapter 1");
                    test.assertTrue(StoryService.getState(server).clock().phase() == Phase.EVENING, "noon passed: evening");
                    level.setDayTime(CalendarRules.DAY_TICKS - 5);
                })
                .thenExecuteAfter(20, () -> {
                    StoryState state = StoryService.getState(server);
                    test.assertTrue(state.clock().day() == 2 && state.clock().phase() == Phase.MORNING, "dawn: day 2, morning");
                    StoryState next = StoryClock.nextDay(server);
                    test.assertTrue(next.clock().day() == 3, "/vg day next in chapter 1 moves to the next dawn");
                    test.assertTrue(CalendarRules.skyDay(level.getDayTime()) == 2, "the sky is at dawn of day 3");
                    test.assertTrue(Checkpoints.list(world).stream().anyMatch(info -> info.kind() == Checkpoints.Kind.SLEEP
                            && info.day() == 3), "a sleep point after the night");
                })
                .thenExecuteAfter(5, () -> {
                    test.assertTrue(StoryService.getState(server).clock().day() == 3, "no second count of the same dawn");
                    cleanup(server, world);
                    level.setDayTime(1000);
                })
                .thenSucceed();
    }

    // ---- Допоміжне ----

    private static FakePlayer setup(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        if (!ZoneService.isStoryWorld(level)) {
            MinecraftServer server = level.getServer();
            try {
                test.assertTrue(server.getCommands().getDispatcher().execute("vg greybox", server.createCommandSourceStack()) == 1,
                        "greybox");
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
        StoryService.reset(level.getServer());
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        player.moveTo(test.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        return player;
    }

    /** Ліжко з двох половин поруч із гравцем. */
    private static BlockPos bed(GameTestHelper test, FakePlayer player) {
        BlockPos foot = test.absolutePos(new BlockPos(2, 2, 2));
        test.getLevel().setBlock(foot, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.FOOT), 2);
        test.getLevel().setBlock(foot.north(), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.HEAD), 2);
        return foot;
    }

    private static boolean daylight(ServerLevel level) {
        return level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    /** Стан нової гри й без точок повернення, щоб інші тести бачили звичайний світ. */
    private static void cleanup(MinecraftServer server, Path world) {
        StoryService.reset(server);
        for (Checkpoints.Kind kind : Set.of(Checkpoints.Kind.values())) {
            try {
                Checkpoints.delete(world, kind);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
