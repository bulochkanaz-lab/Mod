package ua.vilnahramota.server.story;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.scene.SceneRunner;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.ZoneService;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static ua.vilnahramota.core.rules.ChapterOneRules.*;

/**
 * Розділ 1 у грі (М9, TECH_SPEC 3.4, Б1–Б3): коли приходять лицарі, обидві гілки, темниця, торг.
 * Сцени й розмови йдуть синхронно, як у SceneGameTests: FakePlayer не тікає сам і пакетів не отримує.
 * Кожен тест у своїй групі, бо всі вони змінюють спільний стан історії.
 */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChapterOneGameTests {
    private ChapterOneGameTests() {
    }

    /** Лицарі приходять на світанку третього дня, через 40 хвилин гри або коли гравець біля поста (Б1, Б3). */
    @GameTest(template = "test/empty", batch = "chapter1_knights", timeoutTicks = 200)
    public static void knightsComeOnTime(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            player.moveTo(ZoneService.anchor("meadow.wake").pos());
            ChapterOne.check(player);
            test.assertTrue(StoryService.getState(server).counters().containsKey(SURVIVE_START), "survival start is recorded");
            ChapterOne.check(player);
            test.assertTrue(node(server).equals(SURVIVE), "day 1 on the meadow: no knights yet");

            StoryService.apply(server, new StoryEvent.NewDay());
            StoryService.apply(server, new StoryEvent.NewDay());
            ChapterOne.check(player);
            test.assertTrue(node(server).equals(KNIGHTS), "dawn of day 3");
            test.assertTrue(scene(server).equals(ChapterOne.SCENE_KNIGHTS), "the knights scene starts");
            SceneRunner.suspend(player, true);

            StoryService.reset(server);
            ChapterOne.check(player);
            player.moveTo(ZoneService.anchor("road.checkpoint").pos());
            ChapterOne.check(player);
            test.assertTrue(node(server).equals(KNIGHTS), "Б1: the patrol at the road post");
            SceneRunner.suspend(player, true);

            StoryService.reset(server);
            player.moveTo(ZoneService.anchor("meadow.wake").pos());
            int fortyMinutesAgo = (int) (player.level().getGameTime() - 40 * 60 * 20);
            StoryService.apply(server, new StoryEvent.SetCounter(SURVIVE_START, fortyMinutesAgo));
            ChapterOne.check(player);
            test.assertTrue(node(server).equals(KNIGHTS), "Б3: forty minutes without a bed");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /**
     * Опір (Б2): Орест не дійшов за 60 секунд, екран темніє, «Хтось ударив ззаду». Забирають усе, і в темниці
     * сусід ділиться хлібом, а до Дня Терезів лишається 15 днів.
     */
    @GameTest(template = "test/empty", batch = "chapter1_resist", timeoutTicks = 200)
    public static void resistingEndsInTheDungeon(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            StoryService.apply(server, new StoryEvent.NewDay());
            StoryService.apply(server, new StoryEvent.NewDay());
            StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
            player.getInventory().add(new ItemStack(Items.IRON_AXE));
            player.getInventory().add(new ItemStack(Items.OAK_LOG, 20));
            test.assertTrue(SceneRunner.start(player, ChapterOne.SCENE_KNIGHTS), "knights scene");

            play(player, -1, false);
            StoryState state = StoryService.getState(server);
            test.assertTrue(state.hasFlag(RESISTED) && !state.hasFlag(SURRENDERED), "Б2: the timeout means resisting");

            ChapterOne.check(player);
            test.assertTrue(player.getInventory().isEmpty(), "everything is taken");
            test.assertTrue(Confiscated.items(server).size() == 2, "the axe and the logs are kept for the guild quest");
            test.assertTrue(node(server).equals(DUNGEON), "the dungeon");

            play(player, -1, false);
            state = StoryService.getState(server);
            test.assertTrue(player.getInventory().countItem(Items.BREAD) == 1, "the neighbour shares bread");
            test.assertTrue(state.facts().stream().anyMatch(f -> f.id().equals(ChapterOne.FACT_FIFTEEN_DAYS)), "15 days");
            ChapterOne.check(player);
            test.assertTrue(StoryService.getState(server).clock().deadlines().get(DAY_OF_SCALES) == 18,
                    "the Day of Scales is day 18");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /** Здався: верхи до міста, у чоботі один предмет, решту забирають. */
    @GameTest(template = "test/empty", batch = "chapter1_surrender", timeoutTicks = 200)
    public static void surrenderingKeepsOneItem(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
            test.assertTrue(DialogueService.start(player, "c1.knights"), "Orest asks");
            answer(player, 0);
            answer(player, 0);
            test.assertTrue(StoryService.getState(server).hasFlag(SURRENDERED), "surrendered");

            test.assertTrue(SceneRunner.start(player, "c1.ride"), "the ride to the city");
            play(player, -1, false);
            test.assertTrue(scene(server).isEmpty() && node(server).equals(KNIGHTS), "the ride ends at the dungeon door");

            player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
            player.getInventory().setItem(1, new ItemStack(Items.BREAD, 3));
            test.assertTrue(ChapterOne.boot(player, 0), "a diamond goes into the boot");
            test.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 1, "one diamond in the boot");
            test.assertTrue(player.getInventory().countItem(Items.BREAD) == 0, "the bread is taken");
            List<ItemStack> kept = Confiscated.items(server);
            test.assertTrue(kept.stream().filter(s -> s.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum() == 4,
                    "the other four diamonds are confiscated");
            test.assertTrue(node(server).equals(DUNGEON) && StoryService.getState(server).hasFlag(ARRESTED), "arrested");
            test.assertFalse(ChapterOne.boot(player, 0), "no second boot");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /** Ніч у темниці, торг, ім'я для писаря, граф платить — і розділ 2 у бараку графа. */
    @GameTest(template = "test/empty", batch = "chapter1_auction", timeoutTicks = 300)
    public static void auctionSellsTheHeroToTheCount(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        ServerLevel level = test.getLevel();
        try {
            StoryService.apply(server, new StoryEvent.NewDay());
            StoryService.apply(server, new StoryEvent.NewDay());
            StoryService.apply(server, new StoryEvent.GoTo(DUNGEON));
            int day = StoryService.getState(server).clock().day();
            test.assertTrue(ChapterOne.dungeonNight(player), "the hero lies down on the straw");
            test.assertTrue(node(server).equals(AUCTION) && scene(server).equals(ChapterOne.SCENE_AUCTION), "the auction");

            play(player, -1, true);
            StoryState state = StoryService.getState(server);
            test.assertTrue(state.hasFlag(DAWN) && state.clock().day() == day + 1, "the night passed: day 4");
            test.assertTrue(state.hasFlag(NAME_ASKED) && state.progress().heroName().isEmpty(), "the scribe asks the name");

            test.assertTrue(ChapterOne.name(player, "  Максим "), "a name for the scribe");
            test.assertTrue(StoryService.getState(server).progress().heroName().equals("Максим"), "the name is kept");
            test.assertFalse(ChapterOne.name(player, "Друге"), "only one name");

            play(player, -1, true);
            ChapterOne.check(player);
            state = StoryService.getState(server);
            test.assertTrue(state.progress().node().equals(WORK) && state.progress().chapter() == 2, "chapter 2");
            test.assertTrue(state.housing().address() == Address.BARRACKS, "the hero sleeps in the count's barracks");
            test.assertTrue(Checkpoints.list(Checkpoints.worldDir(server)).stream()
                    .anyMatch(info -> info.kind() == Checkpoints.Kind.SLEEP && info.day() == day + 1), "a sleep point");
        } finally {
            cleanup(player);
            level.setDayTime(1000);
        }
        test.succeed();
    }

    /** У справі того, хто опирався, пишуть «буйний». Хто здався, цього рядка не бачить (сценарій, розділ 1, п. 3). */
    @GameTest(template = "test/empty", batch = "chapter1_unruly", timeoutTicks = 200)
    public static void onlyTheUnrulyIsWrittenDown(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        var told = new ArrayList<String>();
        Consumer<DialogueEvent.Line> listener = line -> told.add(line.dialogue());
        NeoForge.EVENT_BUS.addListener(DialogueEvent.Line.class, listener);
        try {
            test.assertTrue(SceneRunner.start(player, "c1.sold"), "sold after surrendering");
            play(player, -1, false);
            test.assertTrue(told.equals(List.of("c1.book", "c1.count")), "surrendered: " + told);

            told.clear();
            StoryService.reset(server);
            StoryService.apply(server, new StoryEvent.SetFlag(RESISTED, true));
            test.assertTrue(SceneRunner.start(player, "c1.sold"), "sold after resisting");
            play(player, -1, false);
            test.assertTrue(told.equals(List.of("c1.book", "c1.unruly", "c1.count")), "resisted: " + told);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            cleanup(player);
        }
        test.succeed();
    }

    /**
     * Б1 у справжньому часі: гравець стоїть біля поста на мосту й дивиться на річку. Орест підходить ногами,
     * питає, і гравець справді встигає здатися до таймауту Б2.
     */
    @GameTest(template = "test/empty", batch = "chapter1_bridge", timeoutTicks = 900)
    public static void surrenderAtTheBridge(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        ServerLevel level = test.getLevel();
        Anchor post = ZoneService.anchor("bridge.post");
        player.moveTo(post.pos().x, post.pos().y, post.pos().z, 180, 0);
        forceChunks(level, post, true);
        int[] ticks = {0};
        test.succeedWhen(() -> {
            if (ticks[0]++ % 10 == 0) {
                ChapterOne.check(player);
            }
            SceneRunner.tickPlayer(player, ContentLoader.current().scenes());
            if (DialogueService.isOpen(player) && !StoryService.getState(server).hasFlag(RESISTED)) {
                double distance = NpcDirector.find("orest").distanceTo(player);
                test.assertTrue(distance <= 4.5, "Orest talks from " + distance + " blocks");
                answer(player, 0);
            }
            test.assertTrue(StoryService.getState(server).hasFlag(SURRENDERED) && scene(server).equals("c1.ride"),
                    "no ride yet: " + node(server) + ", " + scene(server) + ", "
                            + StoryService.getState(server).flags());
            cleanup(player);
            forceChunks(level, post, false);
        });
    }

    /**
     * «Битися» (сценарій, розділ 1): удар по лицарю чи стріла не ранять, але за кілька секунд темніє в очах.
     * Чекати 60 секунд Б2 не треба, і питання Ореста вже не звучить.
     */
    @GameTest(template = "test/empty", batch = "chapter1_fight", timeoutTicks = 200)
    public static void hittingAKnightMeansResisting(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        var scenes = ContentLoader.current().scenes();
        try {
            for (String knight : List.of("orest", "knight_3")) {
                StoryService.reset(server);
                StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
                test.assertTrue(SceneRunner.start(player, ChapterOne.SCENE_KNIGHTS), "knights scene");
                for (int tick = 0; tick < 20; tick++) {
                    SceneRunner.tickPlayer(player, scenes);
                }
                test.assertFalse(StoryService.getState(server).hasFlag(RESISTED), "nobody was hit yet");

                var npc = NpcDirector.find(knight);
                if (knight.equals("orest")) {
                    player.attack(npc);
                } else {
                    var arrow = new Arrow(player.level(), player, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
                    npc.hurt(player.damageSources().arrow(arrow, player), 6);
                }
                test.assertTrue(npc.getHealth() == npc.getMaxHealth(), knight + " is not hurt");
                int ticks = 0;
                while (!StoryService.getState(server).hasFlag(RESISTED) && ticks < 100) {
                    SceneRunner.tickPlayer(player, scenes);
                    test.assertFalse(DialogueService.currentNode(player).orElse("").equals("c1"), "Orest does not ask");
                    ticks++;
                }
                test.assertTrue(ticks < 60, "a few seconds after hitting " + knight + ", not " + ticks + " ticks");
                play(player, -1, false);
                test.assertTrue(!StoryService.getState(server).hasFlag(SURRENDERED) && scene(server).isEmpty(), "knocked out");
                ChapterOne.check(player);
                test.assertTrue(node(server).equals(DUNGEON), "the dungeon");
                SceneRunner.suspend(player, true);
                DialogueService.stop(player);
            }
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /** Поки екран чорний, триває розмова чи камера далеко, герой не може захиститися й не отримує шкоди. */
    @GameTest(template = "test/empty", batch = "chapter1_protect", timeoutTicks = 200)
    public static void theHeroIsSafeWhileHeCannotAct(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        var scenes = ContentLoader.current().scenes();
        try {
            test.assertFalse(blocked(player, player.damageSources().generic()), "no scene, usual survival");
            StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
            SceneRunner.start(player, ChapterOne.SCENE_KNIGHTS);
            SceneRunner.tickPlayer(player, scenes);
            test.assertFalse(blocked(player, player.damageSources().generic()), "the hero can still run and fight");
            SceneRunner.suspend(player, true);

            StoryService.reset(server);
            test.assertTrue(SceneRunner.start(player, "c1.ride"), "the ride");
            for (int tick = 0; tick < 100; tick++) {
                SceneRunner.tickPlayer(player, scenes);
            }
            test.assertTrue(blocked(player, player.damageSources().generic()), "nobody kills the hero during the ride");
            test.assertFalse(blocked(player, player.damageSources().genericKill()), "/kill still works");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /** /vg goto c1.dungeon після /vg reset: сусід говорить і без сцени лицарів. */
    @GameTest(template = "test/empty", batch = "chapter1_goto", timeoutTicks = 100)
    public static void goToTheDungeonStartsItsScene(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            StoryService.goTo(server, DUNGEON);
            ChapterOne.check(player);
            test.assertTrue(scene(server).equals(ChapterOne.SCENE_DUNGEON), "the neighbour's scene");
            play(player, -1, false);
            ChapterOne.check(player);
            test.assertTrue(scene(server).isEmpty() && StoryService.getState(server).clock().deadlines()
                    .containsKey(DAY_OF_SCALES), "it plays once and sets the Day of Scales");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    // ---- Допоміжне ----

    /** Чи зупинить сцена цю шкоду. FakePlayer невразливий завжди, тож питаємо саму подію. */
    private static boolean blocked(ServerPlayer player, DamageSource source) {
        return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(player, new DamageContainer(source, 4))).isCanceled();
    }

    /** Тестовий гравець не вантажить чанки, як справжній, тож тримаємо їх завантаженими на час тесту. */
    private static void forceChunks(ServerLevel level, Anchor center, boolean forced) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setChunkForced((center.blockPos().getX() >> 4) + dx, (center.blockPos().getZ() >> 4) + dz, forced);
            }
        }
    }

    /**
     * «Про сюжет ніщо не натякає» (сценарій, розділ 1): HUD і журналу
     * немає у виживанні, вони з'являються, коли приходять лицарі, і знову зникають після /vg reset.
     */
    @GameTest(template = "test/empty", batch = "chapter1_hud", timeoutTicks = 100)
    public static void theHudIsHiddenWhileTheHeroSurvives(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            StorySync.send(player);
            test.assertFalse(StorySync.shown(player), "survival: nothing hints at the story");
            StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
            StorySync.send(player);
            test.assertTrue(StorySync.shown(player), "the knights came: the story is visible");
            StoryService.reset(server);
            StorySync.send(player);
            test.assertFalse(StorySync.shown(player), "the story starts over: the HUD is hidden again");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /** Герой п'ять хвилин не лягає: сусід один раз каже «Спи, вранці торг» (3.4), і лягти після цього можна. */
    @GameTest(template = "test/empty", batch = "chapter1_hint", timeoutTicks = 200)
    public static void theNeighbourHintsToSleepOnce(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            StoryService.goTo(server, DUNGEON);
            ChapterOne.check(player);
            play(player, -1, false);
            ChapterOne.check(player);
            test.assertTrue(scene(server).isEmpty(), "too early for the hint");

            int fiveMinutesAgo = (int) (player.level().getGameTime() - 5 * 60 * 20);
            StoryService.apply(server, new StoryEvent.SetCounter(DUNGEON_START, fiveMinutesAgo));
            ChapterOne.check(player);
            test.assertTrue(scene(server).equals(ChapterOne.SCENE_SLEEP_HINT), "the neighbour speaks after five minutes");
            play(player, -1, false);
            ChapterOne.check(player);
            test.assertTrue(scene(server).isEmpty() && node(server).equals(DUNGEON), "he says it only once");
            test.assertTrue(ChapterOne.dungeonNight(player), "the hero can still lie down");
        } finally {
            cleanup(player);
        }
        test.succeed();
    }

    /** Екран смерті закриває вікна чобота й імені, тож після відродження вони відкриваються знову. */
    @GameTest(template = "test/empty", batch = "chapter1_windows", timeoutTicks = 100)
    public static void windowsOpenAgainAfterDeath(GameTestHelper test) {
        FakePlayer player = setup(test);
        MinecraftServer server = player.server;
        try {
            StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
            StoryService.apply(server, new StoryEvent.SetFlag(SURRENDERED, true));
            dieAndReturn(test, player, "the boot");
            test.assertTrue(ChapterOne.boot(player, -1), "the boot choice is still accepted");
            test.assertFalse(ChapterOne.waitsForWindow(player), "the boot is answered");

            SceneRunner.suspend(player, true);
            StoryService.reset(server);
            StoryService.apply(server, new StoryEvent.GoTo(AUCTION));
            StoryService.apply(server, new StoryEvent.SetFlag(NAME_ASKED, true));
            dieAndReturn(test, player, "the name");
            test.assertTrue(ChapterOne.name(player, "Максим"), "the name is still accepted");
        } finally {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
            cleanup(player);
        }
        test.succeed();
    }

    private static void dieAndReturn(GameTestHelper test, FakePlayer player, String window) {
        ChapterOne.check(player);
        test.assertTrue(ChapterOne.waitsForWindow(player), window + ": the window is open");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
        test.assertFalse(ChapterOne.waitsForWindow(player), window + ": the death closed it");
        ChapterOne.check(player);
        test.assertTrue(ChapterOne.waitsForWindow(player), window + ": the window is open again");
    }

    private static FakePlayer setup(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        MinecraftServer server = level.getServer();
        if (!ZoneService.isStoryWorld(level)) {
            try {
                test.assertTrue(server.getCommands().getDispatcher().execute("vg greybox", server.createCommandSourceStack()) == 1,
                        "greybox");
            } catch (CommandSyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
        StoryService.reset(server);
        Confiscated.takeAll(server);
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();
        player.moveTo(ZoneService.anchor("meadow.wake").pos());
        return player;
    }

    /**
     * Веде сцени й розмови, доки вони не скінчаться: на кожен вибір відповідає choice (або першим варіантом),
     * репліки гортає. Якщо machine, щокроку кличе машину розділу, як її кличе тік гравця.
     */
    private static void play(ServerPlayer player, int choice, boolean machine) {
        var scenes = ContentLoader.current().scenes();
        for (int tick = 0; tick < 5000; tick++) {
            if (machine) {
                ChapterOne.check(player);
            }
            if (StoryService.getState(player).progress().scene().isEmpty() && !DialogueService.isOpen(player)) {
                return;
            }
            SceneRunner.tickPlayer(player, scenes);
            if (DialogueService.isOpen(player)) {
                answer(player, choice);
            }
        }
        throw new IllegalStateException("The scene did not finish: " + StoryService.getState(player).progress().scene());
    }

    /** Репліку гортає. Якщо вузол не зрушив, це вибір: тоді відповідає варіантом choice (або першим). */
    private static void answer(ServerPlayer player, int choice) {
        String node = DialogueService.currentNode(player).orElseThrow();
        int session = DialogueService.currentSession(player).orElseThrow();
        DialogueService.receive(player, new DialogueChoice(session, node, DialogueChoice.NEXT));
        if (DialogueService.currentSession(player).orElse(-1) == session
                && DialogueService.currentNode(player).orElse("").equals(node)) {
            DialogueService.receive(player, new DialogueChoice(session, node, Math.max(0, choice)));
        }
    }

    private static String node(MinecraftServer server) {
        return StoryService.getState(server).progress().node();
    }

    private static String scene(MinecraftServer server) {
        return StoryService.getState(server).progress().scene();
    }

    /** Новий стан, без сцени, розмови, точок і конфіскованих речей: інші тести бачать звичайний світ. */
    private static void cleanup(ServerPlayer player) {
        MinecraftServer server = player.server;
        SceneRunner.suspend(player, true);
        DialogueService.stop(player);
        StoryService.reset(server);
        Confiscated.takeAll(server);
        player.getInventory().clearContent();
        Path world = Checkpoints.worldDir(server);
        for (Checkpoints.Kind kind : Checkpoints.Kind.values()) {
            try {
                Checkpoints.delete(world, kind);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
