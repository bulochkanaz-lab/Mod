package ua.vilnahramota.server.story;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.ContentSet;
import ua.vilnahramota.core.content.Dialogue;
import ua.vilnahramota.core.content.Effect;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.network.JournalPage;
import ua.vilnahramota.network.StorySnapshot;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.ZoneService;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * М7 у справжньому сервері (runGameTestServer): клік по NPC із розмовою з цілі, креслення, нагороди,
 * collect, deliver, reach, wait, відмова, мета на HUD і сторінка журналу. Контент тестовий, щоб не залежати від
 * сюжетних файлів; після тесту повертається справжній.
 */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class QuestGameTests {
    private static final String DOKIIA = """
            { "id": "test.dokiia", "start": "a", "nodes": {
              "a": { "speaker": "dokiia", "text": "test.dokiia.a", "end": true } } }
            """;
    /** Як приклад 4.3, лише з розмовою в цілі talk (рішення автора 2026-12-21). */
    private static final String ROOF = """
            { "id": "test.roof", "title": "test.roof.title", "chapter": 2,
              "objectives": [
                { "id": "talk", "type": "talk", "npc": "dokiia", "dialogue": "test.dokiia", "text": "test.roof.talk" },
                { "id": "slabs", "type": "blueprint", "blueprint": "test_roof", "count": 6, "text": "test.roof.slabs",
                  "after": ["talk"] } ],
              "hint_after_seconds": 120, "can_decline": true,
              "on_complete": [
                { "type": "add_scale", "scale": "trust_zlata", "value": 5 },
                { "type": "add_scale", "scale": "respect_city", "value": 5 },
                { "type": "add_coins", "value": 10 },
                { "type": "apply_patch", "patch": "test_roof_fixed" } ] }
            """;
    private static final String ERRANDS = """
            { "id": "test.errands", "title": "test.errands.title", "chapter": 2, "hint_after_seconds": 60, "can_decline": false,
              "objectives": [
                { "id": "bread", "type": "collect", "item": "minecraft:bread", "count": 3, "text": "test.errands.bread" },
                { "id": "give", "type": "deliver", "item": "minecraft:bread", "count": 2, "npc": "dokiia",
                  "text": "test.errands.give", "after": ["bread"] },
                { "id": "go", "type": "reach", "anchor": "market.dokiia", "text": "test.errands.go", "after": ["give"] } ] }
            """;
    private static final String WALK = """
            { "id": "test.walk", "title": "test.walk.title", "chapter": 2, "hint_after_seconds": 120, "can_decline": true,
              "objectives": [ { "id": "evening", "type": "wait", "text": "test.walk.evening" } ] }
            """;

    private QuestGameTests() {
    }

    /** Окрема група: тест скидає стан і підміняє контент, тож не повинен іти разом з іншими. */
    @GameTest(template = "test/empty", batch = "quests")
    public static void questsCountWhatThePlayerDoes(GameTestHelper test) {
        MinecraftServer server = test.getLevel().getServer();
        FakePlayer player = FakePlayerFactory.getMinecraft(test.getLevel());
        ContentSet previous = ContentLoader.replaceForTests(content(ContentLoader.current()));
        try {
            player.getInventory().clearContent();
            StoryState start = StoryService.reset(server);

            roof(test, server, player, start);
            errands(test, server, player);
            walk(test, server, player);

            JournalPage page = QuestService.journal(player);
            Map<String, String> statuses = new HashMap<>();
            page.quests().forEach(entry -> statuses.put(entry.id(), entry.status()));
            test.assertTrue(statuses.equals(Map.of("test.roof", QuestState.DONE, "test.errands", QuestState.DONE,
                    "test.walk", QuestState.DONE)), "journal statuses: " + statuses);
        } finally {
            ContentLoader.replaceForTests(previous);
            DialogueService.stop(player);
            player.getInventory().clearContent();
            StoryService.reset(server);
        }
        test.succeed();
    }

    /** Дах: клік по Докії → її розмова → шість блоків креслення → нагороди. */
    private static void roof(GameTestHelper test, MinecraftServer server, FakePlayer player, StoryState start) {
        StoryService.apply(server, new StoryEvent.StartQuest("test.roof"));
        test.assertTrue(QuestService.tracked(player).equals(Optional.of("test.roof")), "new quest is tracked");
        StorySnapshot.Goal goal = StorySync.snapshot(player).goal().orElseThrow();
        test.assertTrue(goal.objective().equals("talk") && goal.needed() == 1 && goal.hintAfterSeconds() == 120,
                "goal is the talk: " + goal);

        test.assertFalse(QuestService.blueprintPlaced(player, "test_roof"), "slabs wait for the talk");
        test.assertFalse(QuestService.talkTo(player, "zlata"), "Zlata has nothing to say for this quest");
        test.assertTrue(QuestService.talkTo(player, "dokiia"), "click on Dokiia starts her dialogue");
        test.assertTrue(DialogueService.isOpen(player), "dialogue is open");
        test.assertFalse(QuestService.talkTo(player, "dokiia"), "no second click while she talks");
        DialogueService.receive(player, new DialogueChoice(DialogueService.currentSession(player).orElseThrow(), "a",
                DialogueChoice.NEXT));
        test.assertFalse(DialogueService.isOpen(player), "dialogue finished");
        test.assertTrue(quest(server, "test.roof").done().equals(Map.of("talk", 1)), "talk counted after the dialogue");

        for (int slab = 1; slab <= 6; slab++) {
            test.assertTrue(QuestService.blueprintPlaced(player, "test_roof"), "slab " + slab);
            if (slab == 2) {
                StorySnapshot.Goal slabs = StorySync.snapshot(player).goal().orElseThrow();
                test.assertTrue(slabs.objective().equals("slabs") && slabs.done() == 2 && slabs.needed() == 6,
                        "HUD shows 2/6: " + slabs);
            }
        }
        test.assertFalse(QuestService.blueprintPlaced(player, "test_roof"), "seventh slab is not needed");

        StoryState after = StoryService.getState(server);
        test.assertTrue(QuestState.DONE.equals(quest(server, "test.roof").status()), "roof is done");
        test.assertTrue(after.scales().trustZlata() == start.scales().trustZlata() + 5, "trust +5");
        test.assertTrue(after.scales().respectCity() == start.scales().respectCity() + 5, "respect +5");
        test.assertTrue(after.purse().coins() == start.purse().coins() + 10, "coins +10");
        test.assertTrue(after.patches().contains("test_roof_fixed"), "roof patch recorded");
        test.assertFalse(QuestService.talkTo(player, "dokiia"), "nothing left to say");
        test.assertTrue(StorySync.snapshot(player).goal().isEmpty(), "no goal without active quests");
    }

    /** Доручення: зібрати хліб, віддати Докії, дійти до якоря. */
    private static void errands(GameTestHelper test, MinecraftServer server, FakePlayer player) {
        StoryService.apply(server, new StoryEvent.StartQuest("test.errands"));
        StoryService.applyEffects(player, List.of(new Effect.GiveItem("minecraft:bread", 1)));
        QuestService.check(player);
        test.assertTrue(quest(server, "test.errands").done().equals(Map.of("bread", 1)), "1 of 3 bread");
        test.assertFalse(QuestService.talkTo(player, "dokiia"), "delivery waits for the bread");

        StoryService.applyEffects(player, List.of(new Effect.GiveItem("minecraft:bread", 2)));
        QuestService.check(player);
        test.assertTrue(QuestService.talkTo(player, "dokiia"), "bread given to Dokiia");
        test.assertTrue(StoryService.countItems(player, "minecraft:bread") == 1, "two loaves taken");

        Anchor anchor = ZoneService.anchor("market.dokiia");
        test.assertTrue(anchor != null, "anchor market.dokiia");
        StorySnapshot.Goal goal = StorySync.snapshot(player).goal().orElseThrow();
        test.assertTrue(goal.objective().equals("go") && goal.target().equals(Optional.of(anchor.pos())),
                "HUD points to the anchor: " + goal);
        player.setPos(anchor.pos().add(10, 0, 0));
        QuestService.check(player);
        test.assertTrue(QuestState.ACTIVE.equals(quest(server, "test.errands").status()), "too far away");
        Vec3 near = anchor.pos().add(1, 0, 1);
        player.setPos(near);
        QuestService.check(player);
        test.assertTrue(QuestState.DONE.equals(quest(server, "test.errands").status()), "errands done");
    }

    /** Відмова й чекання: відмовитися можна, завершити — після зміни фази дня. */
    private static void walk(GameTestHelper test, MinecraftServer server, FakePlayer player) {
        StoryService.apply(server, new StoryEvent.StartQuest("test.walk"));
        test.assertTrue(QuestService.decline(player, "test.walk"), "decline allowed");
        test.assertTrue(QuestState.DECLINED.equals(quest(server, "test.walk").status()), "declined");
        test.assertFalse(QuestService.decline(player, "test.errands"), "finished quest is not declined");

        StoryService.apply(server, new StoryEvent.SetQuest("test.walk", QuestState.STARTED));
        QuestService.check(player);
        test.assertTrue(QuestState.ACTIVE.equals(quest(server, "test.walk").status()), "no phase change yet");
        StoryService.apply(server, new StoryEvent.EndPhase());
        QuestService.check(player);
        test.assertTrue(QuestState.DONE.equals(quest(server, "test.walk").status()), "evening came");
    }

    private static QuestState quest(MinecraftServer server, String id) {
        return StoryService.getState(server).progress().quests().get(id);
    }

    private static ContentSet content(ContentSet real) {
        Map<String, Dialogue> dialogues = new HashMap<>(real.dialogues());
        dialogues.put("test.dokiia", parse(Dialogue.CODEC, DOKIIA));
        Map<String, Quest> quests = new HashMap<>(real.quests());
        for (String json : List.of(ROOF, ERRANDS, WALK)) {
            Quest quest = parse(Quest.CODEC, json);
            quests.put(quest.id(), quest);
        }
        Set<String> npcs = new HashSet<>(real.npcs());
        npcs.add("dokiia");
        return new ContentSet(dialogues, quests, real.scenes(), npcs, real.anchors(), real.balance());
    }

    private static <T> T parse(Codec<T> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }
}
