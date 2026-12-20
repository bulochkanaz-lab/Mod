package ua.vilnahramota.server.npc;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Dialogue;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.server.story.DialogueEvent;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.StoryService;
import ua.vilnahramota.server.world.ZoneService;

import java.util.List;
import java.util.Optional;

@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DialogueNpcGameTests {
    @GameTest(template = "test/empty", batch = "dialogue_npc")
    public static void walkThroughDonkey(GameTestHelper test) throws Exception {
        test.assertTrue(GameTestHooks.isGametestServer(), "Use runGameTestServer");
        var level = test.getLevel();
        var server = level.getServer();
        if (!ZoneService.isStoryWorld(level)) {
            test.assertTrue(server.getCommands().getDispatcher().execute("vg greybox", server.createCommandSourceStack()) == 1,
                    "generate map");
        }
        level.setDayTime(1000);
        // Спостерігач тримає NPC у радіусі симуляції. Для пакетів мода потрібне з'єднання FakePlayer.
        var observer = test.makeMockServerPlayerInLevel();
        observer.moveTo(ZoneService.anchor("count.hen_2").pos());
        level.getChunkSource().move(observer);
        var player = FakePlayerFactory.getMinecraft(level);
        player.moveTo(observer.position());
        var initial = StoryService.reset(server);
        NpcDirector.update(level, initial, Phase.MORNING);
        test.assertTrue(NpcDirector.find("hordii") instanceof StoryNpc guard && guard.named(), "guard at the stable");
        test.assertTrue(named(player, "zlata") && named(player, "hordii"), "names from schedule");
        test.assertFalse(named(player, "les") || named(player, "sonia"), "children start with roles");
        StoryService.setFlag(server, "npc.hanna.named", true);
        test.assertTrue(named(player, "hanna") && named(player, "les") && named(player, "sonia"), "family names");
        StoryService.reset(server);

        var source = player.createCommandSourceStack().withPermission(2);
        test.assertTrue(server.getCommands().getDispatcher().execute("vg dialogue walk1.donkey", source) == 1, "start from data");
        test.runAfterDelay(20, () -> {
            try {
                var zlata = NpcDirector.find("zlata");
                var donkey = NpcDirector.find("podatok");
                test.assertTrue(zlata != null && donkey != null, "both actors present");
                var direction = donkey.getEyePosition().subtract(zlata.getEyePosition()).normalize();
                test.assertTrue(zlata.getLookAngle().dot(direction) > 0.99, "Zlata faces Podatok");
                for (int choice = 0; choice < 3; choice++) {
                    if (choice != 0) {
                        StoryService.reset(server);
                        test.assertTrue(DialogueService.start(player, "walk1.donkey"), "restart from data");
                    }
                    int session = DialogueService.currentSession(player).orElseThrow();
                    for (var node : List.of("a1", "a2", "a3", "a4")) {
                        DialogueService.receive(player, new DialogueChoice(session, node, DialogueChoice.NEXT));
                    }
                    DialogueService.receive(player, new DialogueChoice(session, "c1", choice));
                    DialogueService.receive(player, new DialogueChoice(session, "a5", DialogueChoice.NEXT));
                    test.assertFalse(DialogueService.isOpen(player), "end after answer " + choice);
                    var state = StoryService.getState(level);
                    int gain = state.scales().trustZlata() - initial.scales().trustZlata();
                    test.assertTrue(gain == (choice == 2 ? 0 : 2), "trust after answer " + choice);
                    test.assertTrue(state.hasFlag("zlata.knows_kremin") == (choice == 0), "Kremin after answer " + choice);
                }
            } finally {
                DialogueService.stop(player);
                server.getPlayerList().remove(observer);
                NpcDirector.update(level, StoryService.reset(server), Phase.MORNING);
            }
            test.succeed();
        });
    }

    private static boolean named(ServerPlayer player, String speaker) {
        var node = new Dialogue.Node(Optional.of(speaker), Optional.empty(), Optional.empty(), List.of(),
                Optional.empty(), List.of(), true, false);
        return NeoForge.EVENT_BUS.post(new DialogueEvent.Line(player, "test", "name", node, false)).speakerNamed();
    }
}
