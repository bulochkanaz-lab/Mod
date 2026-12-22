package ua.vilnahramota.server.scene;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.StoryService;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.ZoneService;

import java.util.List;
import java.util.Optional;

/**
 * М9: актори сцен справді доходять ногами (TECH_SPEC 4.4, 5.5). Раніше Орест зупинявся за блок від stop_at, а біля
 * мосту з'являвся під ним, і таймаут щоразу перетворював «здатися» на «Хтось ударив ззаду».
 */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WalkGameTests {
    private static final int CHUNKS = 3;
    private static final int LOADING = 40;
    private static final List<String> RIDERS = List.of("orest", "knight_1", "knight_2", "knight_3");

    /** Реальний час і кроки з JSON. Кабан пробігає повз, а не стає біля гравця. */
    @GameTest(template = "test/empty", batch = "scene_hunt", timeoutTicks = 480)
    public static void huntPassesTheHero(GameTestHelper test) {
        test.assertTrue(GameTestHooks.isGametestServer(), "Use runGameTestServer");
        var level = world(test);
        var player = FakePlayerFactory.getMinecraft(level);
        var meadow = ZoneService.anchor("meadow.wake");
        player.moveTo(meadow.pos(), meadow.yaw(), 0);
        forceChunks(level, meadow, true);
        int[] ticks = {0};
        boolean[] first = {false}, passed = {false};
        test.succeedWhen(() -> {
            int tick = ticks[0]++ - LOADING;
            test.assertTrue(tick >= 0, "loading");
            if (tick == 0) test.assertTrue(SceneRunner.start(player, "c1.knights"), "start hunt");
            SceneRunner.tickPlayer(player, ContentLoader.current().scenes());
            var boar = NpcDirector.find("boar");
            if (boar != null) {
                if (NpcDirector.find("orest") == null) first[0] = true;
                if (boar.position().subtract(meadow.pos()).dot(player.getLookAngle()) < -1) passed[0] = true;
            }
            test.assertTrue(DialogueService.isOpen(player), "waiting for Orest");
            test.assertTrue(first[0] && passed[0], "boar comes first and passes the player");
            test.assertTrue(boar == null, "boar left the scene");
            for (String id : RIDERS) {
                var npc = NpcDirector.find(id);
                test.assertTrue(npc != null && npc.distanceTo(player) < 12, id + " followed the captain");
            }
            SceneRunner.suspend(player, true);
            DialogueService.stop(player);
            StoryService.reset(level.getServer());
            forceChunks(level, meadow, false);
            test.assertTrue(NpcDirector.find("boar") == null, "no boar after cleanup");
        });
    }

    private WalkGameTests() {
    }

    @GameTest(template = "test/empty", batch = "scene_walk", timeoutTicks = 340)
    public static void orestWalksStraight(GameTestHelper test) {
        walk(test, "meadow.wake", 0, new Scene.Spawn("orest", "player", 12), 4);
    }

    @GameTest(template = "test/empty", batch = "scene_walk_diagonal", timeoutTicks = 340)
    public static void orestWalksDiagonally(GameTestHelper test) {
        walk(test, "meadow.wake", 37, new Scene.Spawn("orest", "player", 12), 4);
    }

    /** Як у c1.knights: пост на дорозі, 24 блоки. */
    @GameTest(template = "test/empty", batch = "scene_walk_road", timeoutTicks = 440)
    public static void orestWalksAlongTheRoad(GameTestHelper test) {
        walk(test, "road.checkpoint", 0, new Scene.Spawn("orest", "player", 24), 4);
    }

    /** Гравець на мосту дивиться на річку: Орест з'являється на мосту чи дорозі, а не внизу. */
    @GameTest(template = "test/empty", batch = "scene_walk_bridge", timeoutTicks = 440)
    public static void orestWalksOntoTheBridge(GameTestHelper test) {
        walk(test, "bridge.post", 180, new Scene.Spawn("orest", "player", 24), 4);
    }

    /** Як у c1.sold: граф підходить до помосту за 15 секунд, відведених сценою. */
    @GameTest(template = "test/empty", batch = "scene_walk_count", timeoutTicks = LOADING + 300)
    public static void countWalksToTheBlock(GameTestHelper test) {
        walk(test, "yard.block", 0, new Scene.Spawn("count", "yard.count_from", 0), 3);
    }

    /** Четверо вершників з'являються з одного боку, на землі й не один в одному. */
    @GameTest(template = "test/empty", batch = "scene_riders", timeoutTicks = 100)
    public static void ridersStandInARow(GameTestHelper test) {
        ServerLevel level = world(test);
        var player = test.makeMockServerPlayerInLevel();
        try {
            for (String place : List.of("meadow.wake", "road.checkpoint", "bridge.post")) {
                for (int turn = 0; turn < 360; turn += 45) {
                    Anchor at = ZoneService.anchor(place);
                    player.moveTo(at.pos().x, at.pos().y, at.pos().z, at.yaw() + turn, 0);
                    var actors = new SceneActors(player);
                    try {
                        RIDERS.forEach(id -> actors.spawn(new Scene.Spawn(id, "player", id.equals("orest") ? 24 : 26)));
                        check(test, player.position(), place + " +" + turn);
                    } finally {
                        actors.release();
                    }
                }
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
            StoryService.reset(level.getServer());
        }
        test.succeed();
    }

    private static void check(GameTestHelper test, net.minecraft.world.phys.Vec3 player, String where) {
        var orest = NpcDirector.find("orest").position();
        for (String id : RIDERS) {
            var pos = NpcDirector.find(id).position();
            test.assertTrue(Math.abs(pos.y - player.y) <= 1, where + ": " + id + " is not on the ground " + pos);
            test.assertTrue(pos.distanceTo(player) > 20 && pos.distanceTo(player) < 29, where + ": " + id + " at " + pos);
            test.assertTrue(pos.distanceTo(orest) < 16, where + ": " + id + " came from another side " + pos);
            for (String other : RIDERS) {
                test.assertTrue(id.equals(other) || pos.distanceTo(NpcDirector.find(other).position()) > 1,
                        where + ": " + id + " stands in " + other);
            }
        }
    }

    private static void walk(GameTestHelper test, String anchor, float turn, Scene.Spawn spawn, int stopAt) {
        ServerLevel level = world(test);
        var player = test.makeMockServerPlayerInLevel();
        Anchor at = ZoneService.anchor(anchor);
        player.moveTo(at.pos().x, at.pos().y, at.pos().z, at.yaw() + turn, 0);
        // Тестовий гравець не вантажить чанки, як справжній. Тримаємо їх завантаженими на час тесту.
        forceChunks(level, at, true);
        var actors = new SceneActors(player);
        var walk = new Scene.Walk(spawn.npc(), "player", stopAt, Optional.of(60), Optional.of("late"), Optional.empty());
        int[] ticks = {0};
        test.succeedWhen(() -> {
            int elapsed = ticks[0]++ - LOADING;
            test.assertTrue(elapsed >= 0, "loading chunks around the player");
            if (elapsed == 0) {
                actors.spawn(spawn);
            }
            boolean arrived = actors.walk(walk, elapsed);
            var npc = NpcDirector.find(spawn.npc()).position();
            test.assertTrue(arrived, spawn.npc() + " walks: " + npc + " -> " + player.position());
            double distance = npc.distanceTo(player.position());
            test.assertTrue(distance >= stopAt - 2 && distance <= stopAt + 0.5,
                    spawn.npc() + " stopped " + distance + " blocks away");
            actors.release();
            level.getServer().getPlayerList().remove(player);
            StoryService.reset(level.getServer());
            forceChunks(level, at, false);
        });
    }

    private static ServerLevel world(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var server = level.getServer();
        if (!ZoneService.isStoryWorld(level)) {
            try {
                test.assertTrue(server.getCommands().getDispatcher()
                        .execute("vg greybox", server.createCommandSourceStack()) == 1, "greybox");
            } catch (CommandSyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
        StoryService.reset(server);
        return level;
    }

    private static void forceChunks(ServerLevel level, Anchor center, boolean forced) {
        int x = center.blockPos().getX() >> 4;
        int z = center.blockPos().getZ() >> 4;
        for (int dx = -CHUNKS; dx <= CHUNKS; dx++) {
            for (int dz = -CHUNKS; dz <= CHUNKS; dz++) {
                level.setChunkForced(x + dx, z + dz, forced);
            }
        }
    }
}
