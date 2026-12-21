package ua.vilnahramota.server.scene;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.SceneResume;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.StoryService;
import ua.vilnahramota.server.world.ZoneService;

import java.util.HashSet;
import java.util.Map;

@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SceneGameTests {
    private static final String DEMO = "walk1.donkey";

    private static ServerPlayer setup(GameTestHelper test) throws Exception {
        test.assertTrue(GameTestHooks.isGametestServer(), "Use runGameTestServer");
        var level = test.getLevel();
        var server = level.getServer();
        if (!ZoneService.isStoryWorld(level)) {
            test.assertTrue(server.getCommands().getDispatcher().execute("vg greybox", server.createCommandSourceStack()) == 1,
                    "greybox");
        }
        var player = FakePlayerFactory.getMinecraft(level);
        player.moveTo(ZoneService.anchor("count.hen_2").pos());
        StoryService.reset(server);
        return player;
    }

    private static void reconnect(GameTestHelper test, ServerPlayer player) {
        var before = StoryService.getState(player);
        var tag = StoryState.CODEC.encodeStart(NbtOps.INSTANCE, before).getOrThrow();
        var progress = StoryState.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().progress();
        SceneRunner.suspend(player, true);
        test.assertFalse(DialogueService.isOpen(player), "dialogue released");
        for (var id : progress.resume().actors().keySet()) {
            var mob = NpcDirector.find(id);
            if (mob != null) {
                test.assertTrue(mob.isPushable(), "actor released " + id);
                mob.discard();
            }
        }
        var restored = StoryService.apply(player.server,
                new StoryEvent.SaveScene(progress.scene(), progress.sceneStep(), progress.resume()));
        test.assertTrue(before.equals(restored), "NBT changed " + before.progress() + " into " + restored.progress());
    }

    @GameTest(template = "test/empty", batch = "scene_resume")
    public static void everyStep(GameTestHelper test) throws Exception {
        var player = setup(test);
        var scenes = ContentLoader.current().scenes();
        var exits = new HashSet<Integer>();
        var lines = new HashSet<String>();
        try {
            int result = player.server.getCommands().getDispatcher().execute("vg scene " + DEMO,
                    player.createCommandSourceStack().withPermission(2));
            test.assertTrue(result == 1, "launch scene from resources");
            test.assertFalse(SceneRunner.start(player, DEMO), "second launch while busy");
            for (int tick = 0; tick < 1000; tick++) {
                var progress = StoryService.getState(player).progress();
                if (progress.scene().isEmpty()) break;
                var route = progress.resume().route();
                int index = route.isEmpty() ? progress.sceneStep() : route.getLast();
                if (exits.add(index)) reconnect(test, player);
                SceneRunner.tickPlayer(player, scenes);
                if (!DialogueService.isOpen(player)) continue;
                String node = DialogueService.currentNode(player).orElseThrow();
                if (lines.add(node)) {
                    reconnect(test, player);
                    SceneRunner.tickPlayer(player, scenes);
                    test.assertTrue(DialogueService.currentNode(player).orElse("").equals(node), "restore " + node);
                    test.assertTrue(!NpcDirector.find("zlata").isPushable(), "actor reclaimed");
                }
                int session = DialogueService.currentSession(player).orElseThrow();
                DialogueService.receive(player, new DialogueChoice(session, node, node.equals("c1") ? 0 : DialogueChoice.NEXT));
            }
            var state = StoryService.getState(player);
            test.assertTrue(exits.size() == scenes.get(DEMO).steps().size(), "all steps " + exits);
            test.assertTrue(lines.size() == 6, "all dialogue nodes " + lines);
            test.assertTrue(state.progress().scene().isEmpty() && state.progress().resume().equals(SceneResume.EMPTY), "stop");
            test.assertTrue(state.scales().trustZlata() == StoryState.initial().scales().trustZlata() + 2, "only one award");
            test.assertTrue(state.hasFlag("zlata.knows_kremin"), "choice preserved");
            test.assertTrue(NpcDirector.find("zlata").isPushable(), "actor released after stop");
        } finally {
            SceneRunner.suspend(player, true);
            StoryService.reset(player.server);
        }
        test.succeed();
    }

    @GameTest(template = "test/empty", batch = "scene_actions")
    public static void actions(GameTestHelper test) throws Exception {
        var player = setup(test);
        var scene = Scene.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"id":"test.steps","steps":[
                  {"do":"spawn","npc":"orest","near":"player","distance":4},
                  {"do":"walk","npc":"orest","to":"player","stop_at":5},
                  {"do":"teleport","target":"orest","anchor":"count.guard"},
                  {"do":"walk","npc":"orest","to":"count.gate","timeout":1,"on_timeout":"continue"},
                  {"do":"stop"},
                  {"label":"continue","do":"set_flag","flag":"test.arrived","safe_point":true},
                  {"do":"effects","effects":[{"type":"add_coins","value":7}]},
                  {"do":"branch","if":{"type":"flag","flag":"test.arrived"},"then":"message","else":"bad"},
                  {"label":"bad","do":"stop"},
                  {"label":"message","do":"say","npc":"orest","text":"dlg.walk1.a2"},
                  {"do":"sound","sound":"minecraft:entity.donkey.ambient","at":"orest"},
                  {"do":"wait","seconds":1},
                  {"do":"teleport","target":"player","anchor":"count.report","safe_point":true},
                  {"do":"start_scene","scene":"walk1.donkey"}
                ]}
                """)).getOrThrow();
        var scenes = Map.of(scene.id(), scene);
        try {
            var initial = StoryService.apply(player.server, new StoryEvent.StartScene(scene.id()));
            boolean interrupted = false;
            for (int i = 0; i < 250 && StoryService.getState(player).progress().scene().equals(scene.id()); i++) {
                SceneRunner.tickPlayer(player, scenes);
                var state = StoryService.getState(player);
                if (!interrupted && state.progress().resume().route().size() == 3 && state.hasFlag("test.arrived")) {
                    test.assertTrue(state.progress().sceneStep() == 5, "safe point");
                    reconnect(test, player);
                    interrupted = true;
                }
            }
            var state = StoryService.getState(player);
            test.assertTrue(interrupted && state.progress().scene().equals(DEMO), "branch, timeout and scene transition");
            test.assertTrue(state.purse().coins() == initial.purse().coins() + 7, "effects replayed");
            // FakePlayerNetHandler ігнорує teleport. Перевіряємо цей крок з ігровим з'єднанням.
            var observer = test.makeMockServerPlayerInLevel();
            try {
                new SceneActors(observer).teleport((Scene.Teleport) scene.steps().get(12).action());
                test.assertTrue(observer.distanceToSqr(ZoneService.anchor("count.report").pos()) < 1, "player teleport");
            } finally {
                player.server.getPlayerList().remove(observer);
            }
            test.assertTrue(NpcDirector.find("orest").isPushable(), "release on transition");
        } finally {
            SceneRunner.suspend(player, true);
            StoryService.reset(player.server);
        }
        test.succeed();
    }
}
