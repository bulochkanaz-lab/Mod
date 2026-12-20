package ua.vilnahramota.server.story;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Dialogue;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.DialogueChoice;

import java.util.ArrayList;
import java.util.List;

/**
 * М5 у справжньому сервері (runGameTestServer): розмова через осла від першої репліки до кінця,
 * з ефектами у стані, подіями для NPC і перевіркою неправильних відповідей (TECH_SPEC 3.7).
 */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DialogueGameTests {
    /** Розмова з TECH_SPEC 4.2 і прихований варіант, якого гравець не бачить без прапорця. */
    private static final String DONKEY = """
            {
              "id": "walk1.donkey",
              "start": "a1",
              "nodes": {
                "a1": { "speaker": "zlata",  "text": "dlg.walk1.a1", "look_at": "podatok", "next": "a2" },
                "a2": { "speaker": "hordii", "text": "dlg.walk1.a2", "next": "a3" },
                "a3": { "speaker": "zlata",  "text": "dlg.walk1.a3", "next": "a4" },
                "a4": { "speaker": "hordii", "text": "dlg.walk1.a4", "next": "c1" },
                "c1": { "choices": [
                  { "text": "dlg.walk1.c1.hay", "next": "a5",
                    "effects": [ { "type": "add_scale", "scale": "trust_zlata", "value": 2 },
                                 { "type": "set_flag", "flag": "zlata.knows_kremin" } ] },
                  { "text": "dlg.walk1.c1.carrot", "next": "a5",
                    "effects": [ { "type": "add_scale", "scale": "trust_zlata", "value": 2 } ] },
                  { "text": "dlg.walk1.c1.silent", "next": "a5" },
                  { "text": "dlg.test.secret", "end": true, "if": { "type": "flag", "flag": "test.never" } }
                ] },
                "a5": { "speaker": "zlata", "text": "dlg.walk1.a5", "end": true }
              }
            }
            """;

    private DialogueGameTests() {
    }

    @GameTest(template = "test/empty")
    public static void donkeyConversationPlaysToTheEnd(GameTestHelper test) {
        MinecraftServer server = test.getLevel().getServer();
        FakePlayer player = FakePlayerFactory.getMinecraft(test.getLevel());
        StoryState start = StoryService.reset(server);
        Dialogue dialogue = Dialogue.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(DONKEY)).getOrThrow();

        List<String> lines = new ArrayList<>();
        List<Boolean> closed = new ArrayList<>();
        // Слухачі лишаються до кінця роботи тестового сервера; чужі події вони пропускають.
        NeoForge.EVENT_BUS.addListener((DialogueEvent.Line event) -> {
            if (event.player() == player) {
                lines.add(event.nodeId());
            }
        });
        NeoForge.EVENT_BUS.addListener((DialogueEvent.Closed event) -> {
            if (event.player() == player) {
                closed.add(event.finished());
            }
        });
        try {
            test.assertTrue(DialogueService.start(player, dialogue), "start");
            int session = DialogueService.currentSession(player).orElseThrow();
            assertNode(test, player, "a1");

            DialogueService.receive(player, new DialogueChoice(session + 1, "a1", DialogueChoice.NEXT));
            assertNode(test, player, "a1");
            DialogueService.receive(player, new DialogueChoice(session, "a2", DialogueChoice.NEXT));
            assertNode(test, player, "a1");
            DialogueService.receive(player, new DialogueChoice(session, "a1", 0));
            assertNode(test, player, "a1");

            for (String node : List.of("a1", "a2", "a3", "a4")) {
                DialogueService.receive(player, new DialogueChoice(session, node, DialogueChoice.NEXT));
            }
            assertNode(test, player, "c1");

            DialogueService.receive(player, new DialogueChoice(session, "c1", 3));
            assertNode(test, player, "c1");
            DialogueService.receive(player, new DialogueChoice(session, "c1", 0));
            assertNode(test, player, "a5");
            StoryState after = StoryService.getState(server);
            test.assertTrue(after.hasFlag("zlata.knows_kremin"), "hay answer sets zlata.knows_kremin");
            test.assertTrue(after.scales().trustZlata() == start.scales().trustZlata() + 2, "hay answer adds 2 trust");

            DialogueService.receive(player, new DialogueChoice(session, "a5", DialogueChoice.NEXT));
            test.assertFalse(DialogueService.isOpen(player), "conversation closed after the last line");
            test.assertTrue(lines.equals(List.of("a1", "a2", "a3", "a4", "c1", "a5")), "Line events: " + lines);
            test.assertTrue(closed.equals(List.of(true)), "Closed event: " + closed);

            DialogueService.receive(player, new DialogueChoice(session, "a5", DialogueChoice.NEXT));
            test.assertTrue(closed.size() == 1, "late answer after the end is ignored");

            test.assertTrue(DialogueService.start(player, dialogue), "restart");
            test.assertTrue(DialogueService.start(player, dialogue), "start again while open");
            test.assertTrue(closed.equals(List.of(true, false)), "previous conversation was stopped: " + closed);
            DialogueService.stop(player);
            test.assertFalse(DialogueService.isOpen(player), "stop closes");
            test.assertFalse(DialogueService.start(player, "no.such.dialogue"), "unknown dialogue");
        } finally {
            DialogueService.stop(player);
            StoryService.reset(server);
        }
        test.succeed();
    }

    private static void assertNode(GameTestHelper test, FakePlayer player, String node) {
        String current = DialogueService.currentNode(player).orElse("closed");
        test.assertTrue(current.equals(node), "expected node " + node + ", got " + current);
    }
}
